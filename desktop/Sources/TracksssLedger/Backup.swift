import Foundation

public enum Movement: String, Decodable, CaseIterable {
    case normal = "NORMAL"
    case atm = "ATM"
    case refund = "REFUND"
    case cardBill = "CARD_BILL"
    case transfer = "SELF_TRANSFER"
    case lent = "LENT"
    case borrowed = "BORROWED"
    case repayment = "REPAYMENT"

    public var label: String {
        switch self {
        case .normal: return "Payment"
        case .atm: return "Cash withdrawal"
        case .refund: return "Refund"
        case .cardBill: return "Card payment"
        case .transfer: return "Own transfer"
        case .lent: return "Money lent"
        case .borrowed: return "Money borrowed"
        case .repayment: return "Repayment"
        }
    }
}

public enum Direction: String, Decodable { case debit = "DEBIT", credit = "CREDIT" }

private struct PaymentRow: Decodable {
    let id: Int64
    let amountPaise: Int64
    let direction: Direction
    let kind: Movement
    let occurredAt: Int64
    let counterparty: String?
    let category: String?
    let inCash: Int?
    let possibleDuplicateOf: Int64?
}

public struct Friend: Decodable, Identifiable {
    public let id: Int64
    public let name: String
}

public struct LedgerEntry: Decodable, Identifiable {
    public let id: Int64
    public let personId: Int64
    public let paymentId: Int64
    public let amountPaise: Int64
    let occurredAt: Int64

    public var date: Date { dateFromMillis(occurredAt) }
}

private struct Merchant: Decodable {
    let merchantKey: String
    let name: String?
    let category: String?
    let ownAccount: Int
}

private struct Backup: Decodable {
    let tracksssBackup: Int
    let databaseVersion: Int
    let createdAt: Int64
    let tables: Tables

    struct Tables: Decodable {
        let payment: [PaymentRow]
        let person: [Friend]?
        let ledger_entry: [LedgerEntry]?
        let merchant: [Merchant]?
    }
}

public struct LedgerTransaction: Identifiable {
    public let id: Int64
    public let name: String
    public let date: Date
    public let amount: Int64
    public let direction: Direction
    public let kind: Movement
    public let category: String?
    public let cash: Bool
    public let needsReview: Bool
    public let entries: [LedgerEntry]

    public var isSplit: Bool { kind == .normal && entries.contains { $0.amountPaise > 0 } }
    public var friendPaid: Bool { kind == .normal && entries.contains { $0.amountPaise < 0 } }
    public var yourShare: Int64 { isSplit ? entries.reduce(amount) { $0 - $1.amountPaise } : amount }
    public var label: String {
        if isSplit { return "Split" }
        if friendPaid { return "Friend paid" }
        if kind == .normal { return direction == .credit ? "Income" : "Expense" }
        return kind.label
    }
}

public enum ImportProblem: LocalizedError {
    case invalid, newer, inconsistent, tooLarge

    public var errorDescription: String? {
        switch self {
        case .invalid: return "Select a JSON backup exported from Tracksss on Android."
        case .newer: return "This backup was made by a newer version of Tracksss."
        case .inconsistent: return "The backup contains inconsistent ledger data."
        case .tooLarge: return "This backup is larger than 100 MB."
        }
    }
}

public struct Ledger {
    public static let uncategorised = "Uncategorised"
    public let createdAt: Date
    public let transactions: [LedgerTransaction]
    public let people: [Friend]
    public let entries: [LedgerEntry]
    private let byID: [Int64: LedgerTransaction]

    public init(data: Data) throws {
        guard data.count <= 100_000_000 else { throw ImportProblem.tooLarge }
        struct Header: Decodable { let tracksssBackup: Int; let databaseVersion: Int }
        guard let header = try? JSONDecoder().decode(Header.self, from: data),
              header.tracksssBackup > 0, header.databaseVersion > 0 else { throw ImportProblem.invalid }
        guard header.tracksssBackup == 1, header.databaseVersion <= 8 else { throw ImportProblem.newer }
        guard let backup = try? JSONDecoder().decode(Backup.self, from: data) else { throw ImportProblem.invalid }
        let payments = backup.tables.payment
        let people = backup.tables.person ?? []
        let entries = backup.tables.ledger_entry ?? []
        let merchants = backup.tables.merchant ?? []
        let paymentIDs = Set(payments.map(\.id))
        let personIDs = Set(people.map(\.id))

        // Bound the total magnitude of all amounts before adding or subtracting integers.
        let amounts = payments.map(\.amountPaise) + entries.map(\.amountPaise)
        var remaining: UInt64 = 1_000_000_000_000_000_000
        for amount in amounts {
            guard amount.magnitude <= remaining else { throw ImportProblem.inconsistent }
            remaining -= amount.magnitude
        }
        guard paymentIDs.count == payments.count, personIDs.count == people.count,
              Set(entries.map(\.id)).count == entries.count,
              Set(merchants.map(\.merchantKey)).count == merchants.count,
              payments.allSatisfy({ $0.amountPaise > 0 && validDate($0.occurredAt) }),
              entries.allSatisfy({ personIDs.contains($0.personId) && paymentIDs.contains($0.paymentId) && validDate($0.occurredAt) }),
              validDate(backup.createdAt)
        else { throw ImportProblem.inconsistent }

        let shares = Dictionary(grouping: entries, by: \.paymentId)
        let knownMerchants = Dictionary(uniqueKeysWithValues: merchants.map { ($0.merchantKey, $0) })
        let disputed = Set(payments.compactMap(\.possibleDuplicateOf))
        let resolved: [LedgerTransaction] = payments.map { payment -> LedgerTransaction in
            let key = MerchantCatalog.key(payment.counterparty)
            let merchant = key.flatMap { knownMerchants[$0] }
            let related = shares[payment.id] ?? []
            let isOwnAccount = merchant?.ownAccount == 1
            let isTransfer = isOwnAccount && payment.kind == Movement.normal && related.isEmpty
            let kind: Movement = isTransfer ? .transfer : payment.kind
            let name = merchant?.name ?? payment.counterparty
            var category: String?
            if kind == .atm {
                category = "CASH"
            } else if kind == .refund || (kind == .normal && payment.direction == .debit) {
                category = payment.category ?? merchant?.category
                    ?? MerchantCatalog.category(for: MerchantCatalog.key(merchant?.name))
                    ?? MerchantCatalog.category(for: key)
            }
            return LedgerTransaction(
                id: payment.id, name: name?.isEmpty == false ? name ?? kind.label : kind.label,
                date: dateFromMillis(payment.occurredAt), amount: payment.amountPaise,
                direction: payment.direction, kind: kind, category: category.map(categoryLabel),
                cash: payment.inCash == 1, needsReview: payment.possibleDuplicateOf != nil || disputed.contains(payment.id),
                entries: related
            )
        }
        let transactions = resolved.sorted { $0.date != $1.date ? $0.date > $1.date : $0.id > $1.id }

        self.createdAt = dateFromMillis(backup.createdAt)
        self.transactions = transactions
        self.people = people
        self.entries = entries
        self.byID = Dictionary(uniqueKeysWithValues: transactions.map { ($0.id, $0) })
    }

    public func transaction(_ id: Int64) -> LedgerTransaction? { byID[id] }
    public func friendName(_ id: Int64) -> String? { people.first { $0.id == id }?.name }
}

private func validDate(_ millis: Int64) -> Bool { (0...7_258_118_400_000).contains(millis) }

private func dateFromMillis(_ millis: Int64) -> Date {
    Date(timeIntervalSince1970: TimeInterval(millis) / 1_000)
}

private func categoryLabel(_ category: String) -> String {
    if category.hasPrefix("own:") { return String(category.dropFirst(4)) }
    return category.replacingOccurrences(of: "_", with: " ").capitalized
}

private enum MerchantCatalog {
    struct Rule: Decodable { let name: String; let category: String; let joined: Bool }
    static let rules: [Rule] = {
        guard let url = Bundle.main.url(forResource: "merchant-rules", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let rules = try? JSONDecoder().decode([Rule].self, from: data) else { return [] }
        return rules.sorted { $0.name.count > $1.name.count }
    }()

    static func key(_ name: String?) -> String? {
        let source = (name ?? "").components(separatedBy: "@")[0].uppercased()
        let words = source.replacingOccurrences(of: #"[^\p{L}\p{M}\p{N}&]+"#, with: " ", options: .regularExpression)
            .split(separator: " ")
        guard !words.isEmpty else { return nil }
        let companyWords: Set<Substring> = ["PVT", "PRIVATE", "LTD", "LIMITED", "LLP", "INC"]
        let meaningful = words.filter { !companyWords.contains($0) && !$0.allSatisfy(\.isNumber) }
        return (meaningful.isEmpty ? words : meaningful).joined(separator: " ")
    }

    static func category(for key: String?) -> String? {
        guard let key else { return nil }
        let padded = " \(key) "
        if let match = rules.first(where: { padded.contains(" \($0.name) ") }) { return match.category }
        let first = key.split(separator: " ").first ?? ""
        return rules.first { $0.joined && $0.name.count >= 6 && first.hasPrefix($0.name) }?.category
    }
}
