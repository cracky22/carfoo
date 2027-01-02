import SwiftUI

private let monthInitials = ["J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"]

private func pctDelta(_ cur: Double, _ prev: Double?) -> Double? {
    guard let prev, prev > 0 else { return nil }
    return (cur - prev) / prev * 100.0
}

private func deltaLabel(_ pct: Double) -> String {
    let prefix = pct > 0 ? "▲ +" : (pct < 0 ? "▼ " : "• ")
    return "\(prefix)\(f(pct, 0)) %"
}

struct YearReviewBanner: View {
    @Environment(\.colorScheme) private var colorScheme
    let car: Car
    let review: YearReview
    let action: () -> Void

    var body: some View {
        let onC = CarfooColors.reviewOnGradient(colorScheme)
        let ev = isElectric(car)
        Button {
            Haptics.play(3)
            action()
        } label: {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    Image(systemName: "party.popper.fill")
                        .font(.title3)
                        .foregroundColor(onC)
                        .frame(width: 40, height: 40)
                        .background(onC.opacity(0.14))
                        .clipShape(Circle())
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Dein Jahresrückblick")
                            .font(.caption)
                            .foregroundColor(onC.opacity(0.75))
                        Text("\(review.year)")
                            .font(.title2.bold())
                            .foregroundColor(onC)
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .foregroundColor(onC.opacity(0.75))
                }
                HStack(spacing: 8) {
                    bannerStat("\(f(Double(review.distKm), 0)) km", "gefahren", onC: onC)
                    bannerStat("\(f(review.totalCost, 0)) €", "Gesamtkosten", onC: onC)
                    bannerStat(
                        review.avgCons.map { "\(f($0, 1)) \(energyUnit(car))" } ?? "\(review.refuels)×",
                        review.avgCons != nil ? "Ø pro 100 km" : (ev ? "geladen" : "getankt"),
                        onC: onC
                    )
                }
            }
            .padding(18)
            .background(CarfooColors.reviewGradient(colorScheme))
            .clipShape(RoundedRectangle(cornerRadius: 24))
        }
        .buttonStyle(.plain)
    }

    private func bannerStat(_ value: String, _ label: String, onC: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value)
                .font(.subheadline.bold())
                .foregroundColor(onC)
                .lineLimit(1)
            Text(label)
                .font(.caption2)
                .foregroundColor(onC.opacity(0.75))
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(onC.opacity(0.08))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

struct YearReviewSheetView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.dismiss) private var dismiss
    let car: Car
    let initialYear: Int

    @State private var shownYear: Int

    init(car: Car, initialYear: Int) {
        self.car = car
        self.initialYear = initialYear
        _shownYear = State(initialValue: initialYear)
    }

    var body: some View {
        let choices = Array(Set(availableReviewYears(car, st.entries) + [initialYear])).sorted(by: >)
        let r = calcYearReview(car, st.entries, year: shownYear)

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(car.name)
                        .font(.subheadline)
                        .foregroundColor(.secondary)

                    if choices.count > 1 {
                        Picker("Jahr", selection: $shownYear) {
                            ForEach(choices, id: \.self) { y in
                                Text("\(y)").tag(y)
                            }
                        }
                        .pickerStyle(.segmented)
                    }

                    if let r {
                        let ev = isElectric(car)
                        heroCard(car, r)
                        HStack(spacing: 10) {
                            tile("Strecke", "\(f(Double(r.distKm), 0)) km", pctDelta(Double(r.distKm), r.prevDistKm.map(Double.init)))
                            tile(ev ? "Ladevorgänge" : "Tankvorgänge", "\(r.refuels)×", nil)
                        }
                        HStack(spacing: 10) {
                            tile("Ø Verbrauch", r.avgCons.map { "\(f($0)) \(consUnit(car))" } ?? "-", nil)
                            tile("Ø \(priceLabel(car))", r.avgPpl.map { "\(f($0, 3)) \(priceUnit(car))" } ?? "-", nil)
                        }
                        monthChart(r.monthlyCosts)
                        VStack(spacing: 8) {
                            row(ev ? "Geladen gesamt" : "Getankt gesamt", "\(f(r.liters)) \(energyUnit(car))")
                            row("Kosten pro km", r.costPerKm.map { "\(f($0)) €/km" } ?? "-")
                            if let tm = r.topMonth { row("Teuerster Monat", tm) }
                            row("Einträge gesamt", "\(r.entryCount)")
                        }
                    } else {
                        Text("Für \(shownYear) liegen noch keine Einträge für \(car.name) vor.")
                            .foregroundColor(.secondary)
                    }
                }
                .padding(16)
            }
            .navigationTitle("Jahresrückblick \(shownYear)")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Schließen") { dismiss() }
                }
            }
        }
    }

    private func heroCard(_ car: Car, _ r: YearReview) -> some View {
        let fuelShare = r.totalCost > 0 ? min(max(r.fuelCost / r.totalCost, 0), 1) : 0
        return VStack(alignment: .leading, spacing: 8) {
            Text("Gesamtkosten")
                .font(.caption)
                .foregroundColor(.secondary)
            HStack(alignment: .lastTextBaseline, spacing: 10) {
                Text("\(f(r.totalCost)) €")
                    .font(.largeTitle.bold())
                if let d = pctDelta(r.totalCost, r.prevTotalCost) {
                    Text("\(deltaLabel(d)) vs. \(r.year - 1)")
                        .font(.caption.bold())
                        .foregroundColor(.accentColor)
                }
            }
            GeometryReader { geo in
                HStack(spacing: 0) {
                    Rectangle().fill(Color.accentColor)
                        .frame(width: geo.size.width * CGFloat(fuelShare))
                    Rectangle().fill(Color.accentColor.opacity(0.25))
                }
            }
            .frame(height: 8)
            .clipShape(RoundedRectangle(cornerRadius: 4))
            HStack {
                Text("\(isElectric(car) ? "Strom" : "Sprit") \(f(r.fuelCost)) €")
                Spacer()
                Text("Sonstiges \(f(r.expenseCost)) €")
            }
            .font(.caption)
            .foregroundColor(.secondary)
        }
        .padding(16)
        .background(Color.accentColor.opacity(0.12))
        .clipShape(RoundedRectangle(cornerRadius: 20))
    }

    private func tile(_ label: String, _ value: String, _ delta: Double?) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label).font(.caption).foregroundColor(.secondary)
            Text(value).font(.headline)
            if let delta {
                Text("\(deltaLabel(delta)) vs. Vorjahr")
                    .font(.caption2)
                    .foregroundColor(.accentColor)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 14))
    }

    private func monthChart(_ values: [Double]) -> some View {
        let maxV = values.max() ?? 0
        return VStack(alignment: .leading, spacing: 6) {
            if maxV > 0 {
                Text("Kosten pro Monat")
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(.secondary)
                HStack(alignment: .bottom, spacing: 4) {
                    ForEach(0..<12, id: \.self) { i in
                        let ratio = max(0.03, values[i] / maxV)
                        RoundedRectangle(cornerRadius: 4)
                            .fill(values[i] == maxV ? Color.accentColor : Color.accentColor.opacity(0.35))
                            .frame(height: CGFloat(ratio) * 72)
                            .frame(maxWidth: .infinity)
                    }
                }
                .frame(height: 72, alignment: .bottom)
                HStack(spacing: 4) {
                    ForEach(0..<12, id: \.self) { i in
                        Text(monthInitials[i])
                            .font(.caption2)
                            .foregroundColor(.secondary)
                            .frame(maxWidth: .infinity)
                    }
                }
            }
        }
    }

    private func row(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label).foregroundColor(.secondary)
            Spacer()
            Text(value).fontWeight(.semibold)
        }
        .font(.subheadline)
    }
}
