import SwiftUI
import TracksssLedger

struct Transactions: View {
    let ledger: Ledger
    let month: DateInterval
    @Binding var category: String?
    @State private var query = ""
    @State private var kind: String?
    @State private var selected: Int64?

    var body: some View {
        let all = ledger.transactions(in: month)
        let categories = Set(all.compactMap(\.category)).union([Ledger.uncategorised])
        let kinds = Set(all.map(\.label))
        let search = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let matches = all.filter { item in
            (category == nil || (item.category ?? Ledger.uncategorised) == category) &&
            (kind == nil || item.label == kind) &&
            (search.isEmpty || item.name.localizedCaseInsensitiveContains(search)
                || (item.category ?? "").localizedCaseInsensitiveContains(search))
        }
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                HStack {
                    Image(systemName: "magnifyingglass").foregroundStyle(Theme.secondary)
                    TextField("Search merchant or category", text: $query).textFieldStyle(.plain)
                }
                .padding(9).background(Theme.surface)
                .overlay { Rectangle().strokeBorder(Theme.border) }
                Picker("Category", selection: $category) {
                    Text("All categories").tag(nil as String?)
                    ForEach(categories.sorted(), id: \.self) { Text($0).tag(Optional($0)) }
                    if let category, !categories.contains(category) { Text(category).tag(Optional(category)) }
                }
                .labelsHidden().fixedSize().accessibilityLabel("Category filter")
                Picker("Type", selection: $kind) {
                    Text("All types").tag(nil as String?)
                    ForEach(kinds.sorted(), id: \.self) { Text($0).tag(Optional($0)) }
                }
                .labelsHidden().fixedSize().accessibilityLabel("Transaction type filter")
            }
            Text("\(matches.count) transactions")
                .font(.caption).foregroundStyle(Theme.secondary)
            if matches.isEmpty {
                Card {
                    QuietMessage(icon: "line.3.horizontal.decrease.circle", title: "No matching transactions",
                                 description: "Change the month, search, or filters.")
                }
                Spacer()
            } else {
                Table(matches, selection: $selected) {
                    TableColumn("Merchant") { item in
                        VStack(alignment: .leading, spacing: 3) {
                            Text(item.name).lineLimit(1)
                            if item.needsReview {
                                Text("Possible duplicate").font(.caption2).foregroundStyle(Theme.sand)
                            }
                        }
                    }
                    .width(min: 130, ideal: 190)
                    TableColumn("Date") { item in
                        Text(item.date.formatted(.dateTime.day().month(.abbreviated))).foregroundStyle(Theme.secondary)
                    }
                    .width(min: 57, ideal: 75)
                    TableColumn("Category") { item in
                        Text(item.category ?? "—").foregroundStyle(Theme.secondary)
                    }
                    .width(min: 82, ideal: 120)
                    TableColumn("Type") { item in
                        Text(item.label).foregroundStyle(Theme.secondary)
                    }
                    .width(min: 69, ideal: 96)
                    TableColumn("Amount") { item in
                        Text(transactionAmount(item)).monospacedDigit()
                            .foregroundStyle(item.direction == .credit ? Theme.mint : Theme.primary)
                    }
                    .width(min: 77, ideal: 106)
                    TableColumn("Your share") { item in
                        Text(item.isSplit || item.friendPaid ? rupees(item.yourShare) : "—")
                            .monospacedDigit().foregroundStyle(Theme.violet)
                    }
                    .width(min: 68, ideal: 95)
                }
                .background(Theme.surface)
                if let selected, let item = matches.first(where: { $0.id == selected }), !item.entries.isEmpty {
                    Card(padding: 12) {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(item.label).font(.caption.weight(.semibold))
                            ForEach(item.entries) { entry in
                                HStack {
                                    Text(ledger.friendName(entry.personId) ?? "Friend")
                                    Spacer()
                                    Text(balanceMovement(entry.amountPaise)).monospacedDigit()
                                }
                                .font(.caption)
                            }
                        }
                    }
                }
            }
        }
        .padding(24)
        .onChange(of: month) { _, _ in
            selected = nil
            kind = nil
        }
    }
}

func balanceMovement(_ paise: Int64) -> String {
    paise > 0 ? "+" + rupees(paise) : rupees(paise)
}
