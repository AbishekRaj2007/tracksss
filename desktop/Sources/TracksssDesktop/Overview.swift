import SwiftUI
import Charts
import TracksssLedger

struct Overview: View {
    let ledger: Ledger
    let month: DateInterval
    let openCategory: (String?) -> Void

    var body: some View {
        let totals = ledger.totals(in: month)
        let statements = ledger.statements(in: month)
        let owed = statements.reduce(Int64(0)) { $0 + max(0, $1.closing) }
        let due = statements.reduce(Int64(0)) { $0 + max(0, -$1.closing) }

        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 12) {
                    metric("Spent", totals.spent, "arrow.up.right", Theme.violet)
                    metric("Income", totals.received, "arrow.down.left", Theme.mint)
                    metric("Owed to you", owed, "person", Theme.mint)
                    metric("You owe", due, "person", Theme.sand)
                }
                HStack(alignment: .top, spacing: 16) {
                    trendCard
                        .frame(maxWidth: .infinity)
                    categoryCard(totals)
                        .frame(width: 265)
                }
                Card {
                    VStack(alignment: .leading, spacing: 14) {
                        HStack {
                            SectionHeading(title: "Recent transactions", detail: "Latest payments in this month")
                            Spacer()
                            Button("View all") { openCategory(nil) }.buttonStyle(.link)
                        }
                        let recent = Array(ledger.transactions(in: month).prefix(5))
                        if recent.isEmpty {
                            Text("No transactions this month.").foregroundStyle(Theme.secondary)
                        }
                        ForEach(recent) { item in
                            Divider().overlay(Theme.border)
                            HStack {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(item.name).lineLimit(1)
                                    Text(item.category ?? item.label).font(.caption).foregroundStyle(Theme.secondary)
                                }
                                Spacer()
                                Text(item.date.formatted(.dateTime.day().month(.abbreviated)))
                                    .font(.caption).foregroundStyle(Theme.secondary)
                                Text(transactionAmount(item)).monospacedDigit()
                                    .foregroundStyle(item.direction == .credit ? Theme.mint : Theme.primary)
                                    .frame(width: 105, alignment: .trailing)
                            }
                        }
                    }
                }
            }
            .padding(24)
        }
    }

    private func metric(_ title: String, _ amount: Int64, _ icon: String, _ color: Color) -> some View {
        Card(padding: 15) {
            VStack(alignment: .leading, spacing: 13) {
                Label(title, systemImage: icon).font(.system(size: 12, weight: .medium))
                    .foregroundStyle(Theme.secondary)
                Text(rupees(amount))
                    .font(.system(size: 25, weight: .semibold, design: .rounded))
                    .monospacedDigit().foregroundStyle(color).lineLimit(1).minimumScaleFactor(0.62)
                    .accessibilityLabel("\(title), \(rupees(amount))")
            }
        }
    }

    private var trendCard: some View {
        let calendar = Calendar.current
        let range = (0..<6).reversed().compactMap { offset in
            calendar.date(byAdding: .month, value: -offset, to: month.start)
                .flatMap { calendar.dateInterval(of: .month, for: $0) }
        }
        let periods = range.map { interval in
            (name: interval.start.formatted(.dateTime.month(.abbreviated)), totals: ledger.totals(in: interval))
        }
        return Card {
            VStack(alignment: .leading, spacing: 16) {
                SectionHeading(title: "Monthly trend", detail: "Six months ending in the selected month")
                Chart(periods, id: \.name) { period in
                    BarMark(x: .value("Month", period.name), y: .value("Amount", Double(period.totals.spent) / 100))
                        .position(by: .value("Series", "Spent"))
                        .foregroundStyle(by: .value("Series", "Spent"))
                        .accessibilityValue(rupees(period.totals.spent))
                    BarMark(x: .value("Month", period.name), y: .value("Amount", Double(period.totals.received) / 100))
                        .position(by: .value("Series", "Income"))
                        .foregroundStyle(by: .value("Series", "Income"))
                        .accessibilityValue(rupees(period.totals.received))
                }
                .chartForegroundStyleScale(["Spent": Theme.violet, "Income": Theme.mint])
                .chartLegend(position: .bottom, alignment: .leading, spacing: 9)
                .chartXAxis {
                    AxisMarks { _ in AxisValueLabel().foregroundStyle(Theme.secondary) }
                }
                .chartYAxis {
                    AxisMarks(position: .leading, values: .automatic(desiredCount: 5)) { value in
                        AxisGridLine().foregroundStyle(Theme.border)
                        AxisValueLabel {
                            if let amount = value.as(Double.self) {
                                Text("₹" + amount.formatted(.number.notation(.compactName)))
                                    .foregroundStyle(Theme.secondary)
                            }
                        }
                    }
                }
                .frame(height: 224)
                .accessibilityLabel("Spending and income by month")
            }
        }
    }

    private func categoryCard(_ totals: PeriodTotals) -> some View {
        let ordered = totals.categories.sorted {
            $0.value.magnitude != $1.value.magnitude ? $0.value.magnitude > $1.value.magnitude : $0.key < $1.key
        }
        let largest = ordered.first?.value.magnitude ?? 1
        return Card {
            VStack(alignment: .leading, spacing: 14) {
                SectionHeading(title: "Categories", detail: "Select a category to view payments")
                if ordered.isEmpty {
                    Text("No category activity.").foregroundStyle(Theme.secondary)
                }
                ForEach(ordered.prefix(6), id: \.key) { name, amount in
                    Button {
                        openCategory(name)
                    } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(name).lineLimit(1)
                                Spacer(minLength: 8)
                                Text(rupees(amount)).monospacedDigit()
                            }
                            GeometryReader { geometry in
                                ZStack(alignment: .leading) {
                                    Rectangle().fill(Theme.border)
                                    Rectangle().fill(amount >= 0 ? Theme.violet : Theme.mint)
                                        .frame(width: geometry.size.width * CGFloat(amount.magnitude) / CGFloat(largest))
                                }
                            }
                            .frame(height: 3)
                            .accessibilityHidden(true)
                        }
                        .font(.system(size: 12))
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .frame(minHeight: 264, alignment: .topLeading)
        }
    }
}

func transactionAmount(_ item: LedgerTransaction) -> String {
    item.direction == .debit ? rupees(-item.amount) : "+" + rupees(item.amount)
}
