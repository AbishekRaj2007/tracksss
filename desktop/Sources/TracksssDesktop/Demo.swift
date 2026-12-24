import Foundation
import TracksssLedger

enum Demo {
    static func ledger() throws -> Ledger {
        let calendar = Calendar.current
        let latest = calendar.dateInterval(of: .month, for: .now)!.start
        func stamp(_ months: Int, _ day: Int) -> Int64 {
            let start = calendar.date(byAdding: .month, value: months, to: latest)!
            let date = calendar.date(byAdding: .day, value: day - 1, to: start)!
            return Int64(date.timeIntervalSince1970 * 1_000)
        }

        var payments = [[String: Any]]()
        var entries = [[String: Any]]()
        @discardableResult
        func add(_ name: String, _ paise: Int, _ day: Int, _ month: Int = 0, category: String? = nil,
                 credit: Bool = false, kind: String = "NORMAL", cash: Bool = false) -> Int {
            let id = payments.count + 1
            var row: [String: Any] = [
                "id": id, "amountPaise": paise, "direction": credit ? "CREDIT" : "DEBIT", "kind": kind,
                "occurredAt": stamp(month, day), "counterparty": name, "inCash": cash ? 1 : 0
            ]
            if let category { row["category"] = category }
            payments.append(row)
            return id
        }

        func share(_ payment: Int, _ person: Int, _ amount: Int, _ day: Int, _ month: Int = 0) {
            entries.append([
                "id": entries.count + 1, "paymentId": payment, "personId": person,
                "amountPaise": amount, "occurredAt": stamp(month, day)
            ])
        }

        for month in -5 ... 0 {
            add("Salary", 6_850_000, 1, month, credit: true)
            add("Apartment rent", 1_800_000, 2, month, category: "RENT")
            add("Fresh Market", 325_000 + (month + 5) * 31_850, 7, month, category: "GROCERIES")
            add("Metro pass", 175_000, 9, month, category: "TRAVEL")
            add("Home internet", 89_900, 12, month, category: "BILLS")
            add("Bookshop", 68_500 + (5 + month) * 34_000, 14, month, category: "SHOPPING")
            add("Corner Cafe", 128_000 + (5 - abs(month + 2)) * 38_000, 15, month, category: "FOOD")
        }
        let last = add("Studio lunch", 180_000, 17, -1, category: "FOOD")
        share(last, 1, 60_000, 17, -1)
        let dinner = add("Terrace Kitchen", 246_000, 18, category: "FOOD")
        share(dinner, 1, 82_000, 18)
        share(dinner, 2, 82_000, 18)
        let theatre = add("Weekend tickets", 54_000, 20, category: "ENTERTAINMENT")
        share(theatre, 3, -54_000, 20)
        let repayment = add("Mira", 55_000, 21, credit: true, kind: "REPAYMENT")
        share(repayment, 1, -55_000, 21)
        add("Farmers market", 134_500, 22, category: "GROCERIES", cash: true)
        add("Cash withdrawal", 200_000, 22, kind: "ATM")
        let people: [[String: Any]] = [
            ["id": 1, "name": "Mira"], ["id": 2, "name": "Ravi"], ["id": 3, "name": "Dev"]
        ]
        let backup: [String: Any] = [
            "tracksssBackup": 1, "databaseVersion": 8, "createdAt": Int64(Date.now.timeIntervalSince1970 * 1_000),
            "tables": ["payment": payments, "person": people, "ledger_entry": entries]
        ]
        return try Ledger(data: JSONSerialization.data(withJSONObject: backup))
    }
}
