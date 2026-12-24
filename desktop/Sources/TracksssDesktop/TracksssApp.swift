import SwiftUI
import UniformTypeIdentifiers
import TracksssLedger

@main
struct TracksssApp: App {
    var body: some Scene {
        Window("Tracksss", id: "dashboard") {
            Dashboard()
                .preferredColorScheme(.dark)
                .frame(minWidth: 960, minHeight: 640)
        }
        .defaultSize(width: 1240, height: 820)
        .windowStyle(.hiddenTitleBar)
    }
}

enum Section: String, CaseIterable, Identifiable {
    case overview = "Overview"
    case transactions = "Transactions"
    case people = "Settlements"
    var id: Self { self }

    var icon: String {
        switch self {
        case .overview: return "square.grid.2x2"
        case .transactions: return "arrow.up.arrow.down"
        case .people: return "person.2"
        }
    }

    var subtitle: String {
        switch self {
        case .overview: return "Spending, income and outstanding balances"
        case .transactions: return "Browse and filter the payments in your backup"
        case .people: return "Opening balances, activity and amounts owed by friend"
        }
    }
}

struct Dashboard: View {
    @State private var ledger: Ledger? = try? Demo.ledger()
    @State private var sample = true
    @State private var section = Section.overview
    @State private var month = Calendar.current.dateInterval(of: .month, for: .now)!.start
    @State private var category: String?
    @State private var opening = false
    @State private var pairing = false
    @State private var connection: UUID?
    @State private var phone: PhoneIdentity?
    @State private var code = ""
    @State private var syncTag: String?
    @State private var syncing = false
    @State private var lastSync: Date?
    @State private var syncProblem: String?
    @State private var loading = false
    @State private var error: String?

    var body: some View {
        HStack(spacing: 0) {
            sidebar
            Rectangle().fill(Theme.border).frame(width: 1)
            VStack(spacing: 0) {
                header
                Divider().overlay(Theme.border)
                if let ledger {
                    let interval = Calendar.current.dateInterval(of: .month, for: month)!
                    switch section {
                    case .overview:
                        Overview(ledger: ledger, month: interval) { chosen in
                            category = chosen
                            section = .transactions
                        }
                    case .transactions:
                        Transactions(ledger: ledger, month: interval, category: $category)
                    case .people:
                        Settlements(ledger: ledger, month: interval)
                    }
                } else {
                    QuietMessage(icon: "tray", title: "Open a Tracksss backup",
                                 description: "Export a JSON backup from Tracksss Settings on your phone.")
                        .frame(maxHeight: .infinity)
                }
            }
        }
        .background(Theme.background)
        .foregroundStyle(Theme.primary)
        .tint(Theme.violet)
        .sheet(isPresented: $pairing) {
            PairPhoneSheet { phone, code, snapshot, tag in
                show(snapshot)
                self.phone = phone
                self.code = code
                syncTag = tag
                lastSync = .now
                syncProblem = nil
                connection = UUID()
            }
        }
        .task(id: connection) {
            guard let connection else { return }
            while !Task.isCancelled && self.connection == connection {
                do { try await Task.sleep(for: .seconds(8)) } catch { break }
                await syncNow()
            }
        }
        .fileImporter(isPresented: $opening, allowedContentTypes: [.json]) { result in
            do {
                let url = try result.get()
                loading = true
                Task { await load(url) }
            } catch {
                self.error = "The selected file couldn’t be opened."
            }
        }
        .alert("Can’t open backup", isPresented: Binding(
            get: { error != nil }, set: { if !$0 { error = nil } }
        )) {
            Button("OK") { error = nil }
        } message: {
            Text(error ?? "")
        }
    }

    private var sidebar: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 11) {
                Image(systemName: "chart.line.uptrend.xyaxis")
                    .font(.system(size: 17, weight: .medium))
                    .foregroundStyle(Theme.violet)
                    .frame(width: 32, height: 32)
                    .background(Theme.violet.opacity(0.12), in: RoundedRectangle(cornerRadius: 2))
                Text("Tracksss").font(.system(size: 21, weight: .semibold))
            }
            .padding(.horizontal, 12)
            .padding(.bottom, 30)

            ForEach(Section.allCases) { item in
                Button {
                    section = item
                } label: {
                    Label(item.rawValue, systemImage: item.icon)
                        .font(.system(size: 13, weight: section == item ? .semibold : .medium))
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(section == item ? Theme.violet.opacity(0.13) : Color.clear,
                                    in: RoundedRectangle(cornerRadius: 2))
                        .foregroundStyle(section == item ? Theme.violet : Theme.secondary)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(section == item ? .isSelected : [])
            }

            Spacer()
            Divider().overlay(Theme.border)
            VStack(alignment: .leading, spacing: 8) {
                Label(sample ? "Sample data" : lastSync == nil ? "Local backup" : "Phone snapshot",
                      systemImage: sample ? "sparkle" : "lock")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(Theme.violet)
                Text(sample ? "Open your Android backup to see your own ledger."
                            : "Records are held for this session.")
                    .font(.system(size: 11))
                    .foregroundStyle(Theme.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                if phone != nil {
                    Button("Disconnect phone") { disconnect() }
                        .buttonStyle(.link).font(.system(size: 11))
                }
                if !sample {
                    Button("Clear snapshot") {
                        disconnect()
                        lastSync = nil
                        ledger = try? Demo.ledger()
                        sample = true
                        month = Calendar.current.dateInterval(of: .month, for: .now)!.start
                        category = nil
                    }
                    .buttonStyle(.link)
                    .font(.system(size: 11))
                }
            }
            .padding(12)
        }
        .padding(.horizontal, 12)
        .padding(.top, 49)
        .padding(.bottom, 14)
        .frame(width: 185)
        .background(Theme.sidebar)
    }

    private var header: some View {
        HStack(alignment: .center, spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                Text(section.rawValue).font(.system(size: 28, weight: .semibold))
                Text(section.subtitle).foregroundStyle(Theme.secondary).font(.system(size: 12))
            }
            Spacer(minLength: 12)
            VStack(alignment: .trailing, spacing: 7) {
                HStack(spacing: 12) {
                    monthPicker
                    if phone != nil {
                        Button {
                            Task { await syncNow() }
                        } label: {
                            Label(syncing ? "Syncing…" : "Sync now", systemImage: "arrow.clockwise")
                        }
                        .disabled(syncing || loading)
                    } else {
                        Button { pairing = true } label: { Label("Connect phone", systemImage: "iphone") }
                            .disabled(loading)
                    }
                    Button { opening = true } label: {
                        Label(loading ? "Opening…" : "Open backup", systemImage: "folder")
                    }
                    .keyboardShortcut("o")
                    .buttonStyle(.borderedProminent)
                    .tint(Theme.violet.opacity(0.76))
                    .disabled(loading)
                }
                if let syncProblem {
                    Text(syncProblem).font(.system(size: 11)).foregroundStyle(Theme.sand)
                } else if let lastSync {
                    Text("Last synced · \(lastSync.formatted(date: .abbreviated, time: .shortened))")
                        .font(.system(size: 11)).foregroundStyle(Theme.secondary)
                } else if let ledger, !sample {
                    Text("Snapshot · \(ledger.createdAt.formatted(date: .abbreviated, time: .shortened))")
                        .font(.system(size: 11)).foregroundStyle(Theme.secondary)
                }
            }
        }
        .padding(.horizontal, 24)
        .padding(.top, 32)
        .padding(.bottom, 17)
    }

    private var monthPicker: some View {
        let calendar = Calendar.current
        let firstDate = ledger?.transactions.last?.date ?? month
        let latest = ledger?.transactions.first?.date ?? month
        let lastMonth = calendar.dateInterval(of: .month, for: max(latest, ledger?.createdAt ?? month))!.start
        let firstMonth = calendar.dateInterval(of: .month, for: min(firstDate, lastMonth))!.start
        let count = calendar.dateComponents([.month], from: firstMonth, to: lastMonth).month ?? 0
        return Picker("Month", selection: $month) {
            ForEach(0...max(0, count), id: \.self) { offset in
                if let date = calendar.date(byAdding: .month, value: -offset, to: lastMonth) {
                    Text(date.formatted(.dateTime.month(.wide).year())).tag(date)
                }
            }
        }
        .labelsHidden()
        .fixedSize()
        .accessibilityLabel("Month")
    }

    @MainActor
    private func load(_ url: URL) async {
        defer { loading = false }
        do {
            let imported = try await Task.detached(priority: .userInitiated) {
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                if let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > 100_000_000 {
                    throw ImportProblem.tooLarge
                }
                return try Ledger(data: Data(contentsOf: url, options: .mappedIfSafe))
            }.value
            disconnect()
            lastSync = nil
            show(imported)
        } catch {
            self.error = (error as? ImportProblem)?.errorDescription ?? "The selected file couldn’t be read."
        }
    }

    private func show(_ snapshot: Ledger) {
        ledger = snapshot
        sample = false
        category = nil
        let date = snapshot.transactions.first?.date ?? snapshot.createdAt
        month = Calendar.current.dateInterval(of: .month, for: date)!.start
        section = .overview
    }

    private func disconnect() {
        connection = nil
        phone = nil
        code = ""
        syncTag = nil
        syncProblem = nil
        syncing = false
    }

    @MainActor
    private func syncNow() async {
        guard let phone, let connection, !syncing, !loading else { return }
        syncing = true
        defer { if self.connection == connection { syncing = false } }
        do {
            let (snapshot, tag) = try await PhoneSync.refresh(phone, code: code, tag: syncTag)
            guard self.connection == connection, !Task.isCancelled else { return }
            if let snapshot {
                ledger = snapshot
                let calendar = Calendar.current
                let newest = max(snapshot.transactions.first?.date ?? snapshot.createdAt, snapshot.createdAt)
                let oldest = min(snapshot.transactions.last?.date ?? snapshot.createdAt, newest)
                let earliestMonth = calendar.dateInterval(of: .month, for: oldest)!.start
                let latestMonth = calendar.dateInterval(of: .month, for: newest)!.start
                month = min(latestMonth, max(earliestMonth, month))
            }
            syncTag = tag
            lastSync = .now
            syncProblem = nil
        } catch {
            guard self.connection == connection, !Task.isCancelled else { return }
            if PhoneSync.requiresPairing(error) { disconnect() }
            syncProblem = PhoneSync.message(error)
        }
    }

}
