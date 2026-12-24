import Foundation

public struct PeriodTotals {
    public let spent: Int64
    public let received: Int64
    public let categories: [String: Int64]
}

public struct FriendStatement: Identifiable {
    public let friend: Friend
    public let opening: Int64
    public let entries: [LedgerEntry]
    public var closing: Int64 { entries.reduce(opening) { $0 + $1.amountPaise } }
    public var id: Int64 { friend.id }
}

extension Ledger {
    public func transactions(in interval: DateInterval) -> [LedgerTransaction] {
        transactions.filter { $0.date >= interval.start && $0.date < interval.end }
    }

    public func totals(in interval: DateInterval) -> PeriodTotals {
        var categories: [String: Int64] = [:]
        var received: Int64 = 0
        var withdrawn: Int64 = 0
        var cashUsed: Int64 = 0
        for item in transactions(in: interval) {
            let category = item.category ?? Self.uncategorised
            switch item.kind {
            case .transfer, .cardBill, .borrowed: break
            case .lent, .repayment:
                if item.cash && item.direction == .debit { cashUsed += item.amount }
            case .refund:
                categories[category, default: 0] -= item.amount
            case .atm: withdrawn += item.amount
            case .normal:
                if item.direction == .credit {
                    received += item.amount
                } else {
                    categories[category, default: 0] += item.yourShare
                    if item.cash { cashUsed += item.amount }
                }
            }
        }
        if withdrawn > cashUsed { categories["Cash", default: 0] += withdrawn - cashUsed }
        categories = categories.filter { $0.value != 0 }
        return PeriodTotals(spent: categories.values.reduce(0, +), received: received, categories: categories)
    }

    public func statements(in interval: DateInterval) -> [FriendStatement] {
        let grouped = Dictionary(grouping: entries.filter { $0.date < interval.end }, by: \.personId)
        return people.compactMap { person in
            let entries = grouped[person.id] ?? []
            let opening = entries.filter { $0.date < interval.start }.reduce(0) { $0 + $1.amountPaise }
            let activity = entries.filter { $0.date >= interval.start }
                .sorted { $0.date != $1.date ? $0.date < $1.date : $0.id < $1.id }
            return opening == 0 && activity.isEmpty ? nil
                : FriendStatement(friend: person, opening: opening, entries: activity)
        }.sorted { $0.friend.name.localizedStandardCompare($1.friend.name) == .orderedAscending }
    }
}

/// Format Indian rupees using integer paise, including lakh and crore grouping.
public func rupees(_ paise: Int64) -> String {
    let magnitude = paise.magnitude
    let whole = String(magnitude / 100)
    let cents = magnitude % 100
    var groups = [String(whole.suffix(3))]
    var leading = whole.dropLast(min(3, whole.count))
    while !leading.isEmpty {
        groups.insert(String(leading.suffix(2)), at: 0)
        leading = leading.dropLast(min(2, leading.count))
    }
    let fraction = cents == 0 ? "" : cents < 10 ? ".0\(cents)" : ".\(cents)"
    return (paise < 0 ? "−" : "") + "₹" + groups.joined(separator: ",") + fraction
}
