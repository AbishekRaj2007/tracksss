import Foundation
import TracksssLedger

@main
struct AnalysisTests {
    static func main() throws {
        let suite = AnalysisTests()
        try suite.testAndroidBackupPreservesPaiseAndLedgerRules()
        suite.testInvalidNewerAndInconsistentBackupsFail()
        print("Desktop ledger checks passed.")
    }

    private func equal<T: Equatable>(_ actual: T, _ expected: T, line: UInt = #line) {
        precondition(actual == expected, "Ledger assertion failed at line \(line)")
    }

    private func rejects(_ text: String, _ expected: ImportProblem) {
        do {
            _ = try Ledger(data: Data(text.utf8))
            preconditionFailure("Import accepted an invalid backup")
        } catch {
            equal(error as? ImportProblem, expected)
        }
    }

    private let month = DateInterval(
        start: Date(timeIntervalSince1970: 1_735_689_600), end: Date(timeIntervalSince1970: 1_738_368_000)
    )

    func testAndroidBackupPreservesPaiseAndLedgerRules() throws {
        let ledger = try Ledger(data: Data(fixture.utf8))
        let totals = ledger.totals(in: month)
        equal(totals.spent, 61_899)
        equal(totals.received, 120_000)
        equal(totals.categories, ["Food": 38_999, "Cash": 13_000, "Pantry": 9_900])
        equal(ledger.transaction(2)?.yourShare, 40_000)
        equal(ledger.transaction(9)?.category, "Pantry")
        equal(ledger.transaction(8)?.kind, .transfer)
        let statements = ledger.statements(in: month)
        equal(statements.map(\.id), [1, 2])
        equal(statements.map(\.opening), [3_000, 0])
        equal(statements.map(\.closing), [17_000, 20_000])
        equal(statements.first?.entries.map(\.paymentId), [2, 4])
        equal(rupees(12_345_625), "₹1,23,456.25")
    }

    func testInvalidNewerAndInconsistentBackupsFail() {
        rejects("{}", .invalid)
        rejects(fixture.replacingOccurrences(of: "\"databaseVersion\":8", with: "\"databaseVersion\":9"), .newer)
        rejects(fixture.replacingOccurrences(of: "\"personId\":1", with: "\"personId\":99"), .inconsistent)
    }

    private let fixture = """
    {"tracksssBackup":1,"databaseVersion":8,"createdAt":1738367999000,"tables":{
      "person":[{"id":1,"name":"Mira"},{"id":2,"name":"Ravi"}],
      "merchant":[{"merchantKey":"SAVINGS","ownAccount":1},{"merchantKey":"MARKET","category":"own:Pantry","ownAccount":0}],
      "payment":[
        {"id":1,"direction":"DEBIT","kind":"LENT","amountPaise":3000,"occurredAt":1735689599000},
        {"id":2,"direction":"DEBIT","kind":"NORMAL","amountPaise":80000,"occurredAt":1735689600000,"counterparty":"Swiggy Limited"},
        {"id":3,"direction":"CREDIT","kind":"REFUND","amountPaise":1001,"occurredAt":1735800000000,"counterparty":"Swiggy"},
        {"id":4,"direction":"CREDIT","kind":"REPAYMENT","amountPaise":6000,"occurredAt":1735900000000},
        {"id":5,"direction":"DEBIT","kind":"ATM","amountPaise":20000,"occurredAt":1735950000000},
        {"id":6,"direction":"DEBIT","kind":"REPAYMENT","amountPaise":7000,"occurredAt":1735960000000,"inCash":1},
        {"id":7,"direction":"CREDIT","kind":"NORMAL","amountPaise":120000,"occurredAt":1736000000000},
        {"id":8,"direction":"DEBIT","kind":"NORMAL","amountPaise":100000,"occurredAt":1736100000000,"counterparty":"Savings"},
        {"id":9,"direction":"DEBIT","kind":"NORMAL","amountPaise":9900,"occurredAt":1736200000000,"counterparty":"Market"},
        {"id":10,"direction":"DEBIT","kind":"LENT","amountPaise":999,"occurredAt":1738368000000}
      ],
      "ledger_entry":[
        {"id":1,"personId":1,"paymentId":1,"amountPaise":3000,"occurredAt":1735689599000},
        {"id":2,"personId":1,"paymentId":2,"amountPaise":20000,"occurredAt":1735689600000},
        {"id":3,"personId":2,"paymentId":2,"amountPaise":20000,"occurredAt":1735689600000},
        {"id":4,"personId":1,"paymentId":4,"amountPaise":-6000,"occurredAt":1735900000000},
        {"id":5,"personId":1,"paymentId":10,"amountPaise":999,"occurredAt":1738368000000}
      ]
    }}
    """
}
