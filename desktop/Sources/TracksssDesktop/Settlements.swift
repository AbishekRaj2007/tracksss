import SwiftUI
import TracksssLedger

struct Settlements: View {
    let ledger: Ledger
    let month: DateInterval
    @State private var selected: Int64?

    var body: some View {
        let statements = ledger.statements(in: month)
        let current = statements.first { $0.id == selected } ?? statements.first
        VStack {
            if let current {
                HStack(alignment: .top, spacing: 16) {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 7) {
                            SectionHeading(title: "Friends").padding(.bottom, 8)
                            ForEach(statements) { statement in
                                Button {
                                    selected = statement.id
                                } label: {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Text(statement.friend.name).font(.system(size: 14, weight: .semibold))
                                        Text(balanceLabel(statement.closing)).font(.system(size: 12))
                                            .foregroundStyle(balanceColor(statement.closing))
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(12)
                                    .background(current.id == statement.id ? Theme.violet.opacity(0.12) : Theme.surface)
                                    .overlay {
                                        Rectangle().strokeBorder(current.id == statement.id ? Theme.violet.opacity(0.4) : Theme.border)
                                    }
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(current.id == statement.id ? .isSelected : [])
                            }
                        }
                    }
                    .frame(width: 205)

                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            Card {
                                VStack(alignment: .leading, spacing: 13) {
                                    SectionHeading(title: current.friend.name, detail: month.start.formatted(.dateTime.month(.wide).year()))
                                    Text(balanceLabel(current.closing))
                                        .font(.system(size: 25, weight: .semibold, design: .rounded))
                                        .foregroundStyle(balanceColor(current.closing))
                                    Divider().overlay(Theme.border)
                                    HStack {
                                        Text("Opening balance").foregroundStyle(Theme.secondary)
                                        Spacer()
                                        Text(balanceLabel(current.opening))
                                    }
                                    .font(.system(size: 13))
                                }
                            }
                            Card {
                                VStack(alignment: .leading, spacing: 12) {
                                    SectionHeading(title: "Monthly statement",
                                                   detail: "+ increases what they owe you. − reduces it.")
                                    if current.entries.isEmpty {
                                        Text("No activity this month.").foregroundStyle(Theme.secondary)
                                    } else {
                                        LazyVStack(alignment: .leading, spacing: 9) {
                                            ForEach(current.entries) { entry in
                                                Divider().overlay(Theme.border)
                                                HStack(spacing: 12) {
                                                    let transaction = ledger.transaction(entry.paymentId)
                                                    VStack(alignment: .leading, spacing: 4) {
                                                        Text(transaction?.name ?? "Payment").lineLimit(1)
                                                        Text("\(entry.date.formatted(.dateTime.day().month(.abbreviated))) · \(transaction?.label ?? "Entry")")
                                                            .font(.caption).foregroundStyle(Theme.secondary)
                                                    }
                                                    Spacer()
                                                    Text(balanceMovement(entry.amountPaise)).monospacedDigit()
                                                        .foregroundStyle(balanceColor(entry.amountPaise))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Card {
                    QuietMessage(icon: "person.2", title: "No balances for this month",
                                 description: "Select a different month to see past activity.")
                }
                Spacer()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(24)
    }

    private func balanceLabel(_ paise: Int64) -> String {
        if paise > 0 { return "Owes you \(rupees(paise))" }
        if paise < 0 { return "You owe \(rupees(-paise))" }
        return "Settled"
    }

    private func balanceColor(_ paise: Int64) -> Color {
        if paise > 0 { return Theme.mint }
        if paise < 0 { return Theme.sand }
        return Theme.secondary
    }
}
