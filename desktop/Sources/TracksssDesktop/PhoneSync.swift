import CryptoKit
import Foundation
import Security
import SwiftUI
import TracksssLedger

struct PhoneAddress: Equatable {
    let host: String
    let port: Int

    init(_ input: String) throws {
        let parts = input.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: ":", omittingEmptySubsequences: false)
        guard parts.count == 2, let port = Int(parts[1]), (1...65535).contains(port) else { throw SyncProblem.address }
        let bytes = parts[0].split(separator: ".", omittingEmptySubsequences: false).compactMap { UInt8($0) }
        guard parts[0].split(separator: ".", omittingEmptySubsequences: false).count == 4, bytes.count == 4,
              bytes[0] == 10 ||
              (bytes[0] == 172 && (16...31).contains(bytes[1])) ||
              (bytes[0] == 192 && bytes[1] == 168)
        else { throw SyncProblem.address }
        self.host = bytes.map(String.init).joined(separator: ".")
        self.port = port
    }

    func url(_ path: String) -> URL { URL(string: "https://\(host):\(port)\(path)")! }
}

private enum SyncProblem: LocalizedError {
    case address, unreachable, fingerprint, code, response

    var errorDescription: String? {
        switch self {
        case .address: return "Enter the private Wi-Fi address and port shown on your phone."
        case .unreachable: return "Couldn’t reach the phone. Keep Mac sync open on the same Wi-Fi and try again."
        case .fingerprint: return "The phone’s fingerprint changed. Check the phone and connect again."
        case .code: return "The pairing code was rejected. Check the code or start a fresh session on the phone."
        case .response: return "The phone sent an unsupported sync response."
        }
    }
}

struct PhoneIdentity: Equatable {
    let address: PhoneAddress
    let digest: Data
    var fingerprint: String {
        let hex = digest.prefix(16).map { String(format: "%02X", $0) }.joined()
        return stride(from: 0, to: hex.count, by: 4).map { offset in
            let start = hex.index(hex.startIndex, offsetBy: offset)
            return String(hex[start..<hex.index(start, offsetBy: 4)])
        }.joined(separator: " ")
    }
}

/// A probe sends no pairing code. Every request with credentials pins the exact certificate inspected in the probe.
private final class PhoneConnection: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    private let address: PhoneAddress
    private let expectedDigest: Data?
    private let lock = NSLock()
    private var observed: Data?

    init(address: PhoneAddress, expectedDigest: Data?) {
        self.address = address
        self.expectedDigest = expectedDigest
    }

    var observedDigest: Data? { lock.withLock { observed } }

    func urlSession(
        _ session: URLSession,
        didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping @Sendable (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
              challenge.protectionSpace.host == address.host,
              challenge.protectionSpace.port == address.port,
              let trust = challenge.protectionSpace.serverTrust,
              let certificate = (SecTrustCopyCertificateChain(trust) as? [SecCertificate])?.first
        else {
            completionHandler(.cancelAuthenticationChallenge, nil)
            return
        }
        let digest = Data(SHA256.hash(data: SecCertificateCopyData(certificate) as Data))
        lock.withLock { observed = digest }
        guard expectedDigest == nil || expectedDigest == digest else {
            completionHandler(.cancelAuthenticationChallenge, nil)
            return
        }
        completionHandler(.useCredential, URLCredential(trust: trust))
    }

    func urlSession(
        _ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping @Sendable (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        urlSession(session, didReceive: challenge, completionHandler: completionHandler)
    }

    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }

    func session() -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.timeoutIntervalForRequest = 8
        config.timeoutIntervalForResource = 30
        config.connectionProxyDictionary = [:]
        config.tlsMinimumSupportedProtocolVersion = .TLSv12
        return URLSession(configuration: config, delegate: self, delegateQueue: nil)
    }
}

enum PhoneSync {
    static func inspect(_ input: String) async throws -> PhoneIdentity {
        let address = try PhoneAddress(input)
        let connection = PhoneConnection(address: address, expectedDigest: nil)
        let session = connection.session()
        defer { session.invalidateAndCancel() }
        let (_, response) = try await session.bytes(for: URLRequest(url: address.url("/identity")), delegate: connection)
        guard (response as? HTTPURLResponse)?.statusCode == 204, let digest = connection.observedDigest else {
            throw SyncProblem.response
        }
        return PhoneIdentity(address: address, digest: digest)
    }

    static func refresh(_ phone: PhoneIdentity, code: String, tag: String?) async throws -> (Ledger?, String?) {
        let connection = PhoneConnection(address: phone.address, expectedDigest: phone.digest)
        let session = connection.session()
        defer { session.invalidateAndCancel() }
        var request = URLRequest(url: phone.address.url("/snapshot"))
        request.setValue("Bearer " + code, forHTTPHeaderField: "Authorization")
        if let tag { request.setValue(tag, forHTTPHeaderField: "If-None-Match") }
        let (stream, response): (URLSession.AsyncBytes, URLResponse)
        do {
            (stream, response) = try await session.bytes(for: request, delegate: connection)
        } catch {
            if let observed = connection.observedDigest, observed != phone.digest { throw SyncProblem.fingerprint }
            throw error
        }
        guard let http = response as? HTTPURLResponse else { throw SyncProblem.response }
        if http.statusCode == 304 { return (nil, tag) }
        if http.statusCode == 401 { throw SyncProblem.code }
        guard http.statusCode == 200, http.mimeType == "application/json" else { throw SyncProblem.response }
        let limit = 100_000_000
        if http.expectedContentLength > limit { throw ImportProblem.tooLarge }
        var data = Data()
        if http.expectedContentLength > 0 { data.reserveCapacity(Int(http.expectedContentLength)) }
        for try await byte in stream {
            if data.count >= limit { throw ImportProblem.tooLarge }
            data.append(byte)
        }
        let ledger = try await Task.detached(priority: .userInitiated) { try Ledger(data: data) }.value
        return (ledger, http.value(forHTTPHeaderField: "ETag"))
    }

    static func message(_ error: Error) -> String {
        (error as? SyncProblem)?.errorDescription ?? (error as? ImportProblem)?.errorDescription
            ?? SyncProblem.unreachable.errorDescription!
    }

    static func requiresPairing(_ error: Error) -> Bool {
        switch error as? SyncProblem {
        case .code, .fingerprint: return true
        default: return false
        }
    }
}

struct PairPhoneSheet: View {
    var connected: (PhoneIdentity, String, Ledger, String?) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var address = ""
    @State private var code = ""
    @State private var phone: PhoneIdentity?
    @State private var error: String?
    @State private var working = false
    @State private var task: Task<Void, Never>?

    var body: some View {
        VStack(alignment: .leading, spacing: 15) {
            Text("Connect your phone").font(.title2.weight(.semibold))
            Text("On Android, open Settings → Mac sync on the same Wi-Fi and tap Start Mac sync.")
                .foregroundStyle(Theme.secondary)
            if let phone {
                Text("Compare this fingerprint with the one on your phone. If they match, enter the pairing code.")
                Text(phone.fingerprint).font(.system(.body, design: .monospaced)).textSelection(.enabled)
                    .foregroundStyle(Theme.violet)
                SecureField("Pairing code", text: $code).textFieldStyle(.roundedBorder)
            } else {
                TextField("Address and port from your phone", text: $address)
                    .textFieldStyle(.roundedBorder)
            }
            if let error { Text(error).foregroundStyle(Theme.sand) }
            HStack {
                Button("Cancel", role: .cancel) { dismiss() }.keyboardShortcut(.cancelAction)
                if phone != nil {
                    Button("Change address") {
                        phone = nil
                        code = ""
                        error = nil
                    }.disabled(working)
                }
                Spacer()
                Button(working ? "Connecting…" : phone == nil ? "Check fingerprint" : "Fingerprint matches · Sync") {
                    connect()
                }
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
                .disabled(working || (phone == nil ? address.isEmpty : !validCode))
            }
        }
        .padding(24).frame(width: 470)
        .background(Theme.surface)
        .onDisappear { task?.cancel() }
    }

    private var validCode: Bool { code.utf8.count == 9 && code.utf8.allSatisfy { (48...57).contains($0) } }

    private func connect() {
        working = true
        error = nil
        task = Task {
            defer { working = false }
            do {
                if let phone {
                    let (ledger, tag) = try await PhoneSync.refresh(phone, code: code, tag: nil)
                    try Task.checkCancellation()
                    guard let ledger else { throw SyncProblem.response }
                    connected(phone, code, ledger, tag)
                    dismiss()
                } else {
                    let found = try await PhoneSync.inspect(address)
                    try Task.checkCancellation()
                    phone = found
                }
            } catch {
                if !Task.isCancelled { self.error = PhoneSync.message(error) }
            }
        }
    }
}
