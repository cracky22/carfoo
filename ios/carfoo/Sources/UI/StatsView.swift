import SwiftUI

struct LineChartView: View {
    let pts: [(Int64, Double)]
    let unit: String
    var formatX: (Int64) -> String = dt

    @Environment(\.colorScheme) private var colorScheme
    @State private var selectedIndex: Int = 0
    @State private var progress: CGFloat = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if pts.count < 2 {
                Text("zu wenig Daten")
                    .foregroundColor(.secondary)
                    .padding(.vertical, 24)
            } else {
                let idx = min(max(selectedIndex, 0), pts.count - 1)
                let accent = CarfooColors.primary(colorScheme)
                Text("\(f(pts[idx].1)) \(unit) · \(formatX(pts[idx].0))")
                    .font(.headline)
                    .foregroundColor(accent)

                GeometryReader { geo in
                    let w = geo.size.width
                    let h = geo.size.height
                    let minV = pts.map(\.1).min() ?? 0
                    let maxV = pts.map(\.1).max() ?? 1
                    let range = maxV > minV ? (maxV - minV) : 1.0
                    let xAt: (Int) -> CGFloat = { i in
                        12 + CGFloat(i) * (w - 24) / CGFloat(max(1, pts.count - 1))
                    }
                    let yAt: (Double) -> CGFloat = { v in
                        h - 12 - CGFloat((v - minV) / range) * (h - 24)
                    }

                    Canvas { context, size in
                        for g in 0...3 {
                            let y = 12 + CGFloat(g) * (size.height - 24) / 3.0
                            var grid = Path()
                            grid.move(to: CGPoint(x: 0, y: y))
                            grid.addLine(to: CGPoint(x: size.width, y: y))
                            context.stroke(grid, with: .color(.secondary.opacity(0.25)), lineWidth: 1)
                        }

                        var line = Path()
                        for (i, p) in pts.enumerated() {
                            let pt = CGPoint(x: xAt(i), y: yAt(p.1))
                            if i == 0 { line.move(to: pt) } else { line.addLine(to: pt) }
                        }

                        context.drawLayer { layer in
                            layer.clip(to: Path(CGRect(x: 0, y: 0, width: size.width * progress, height: size.height)))
                            var fill = line
                            fill.addLine(to: CGPoint(x: xAt(pts.count - 1), y: size.height))
                            fill.addLine(to: CGPoint(x: xAt(0), y: size.height))
                            fill.closeSubpath()
                            layer.fill(fill, with: .color(accent.opacity(0.14)))
                            layer.stroke(line, with: .color(accent), style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                            for (i, p) in pts.enumerated() {
                                let c = CGPoint(x: xAt(i), y: yAt(p.1))
                                layer.fill(Path(ellipseIn: CGRect(x: c.x - 3, y: c.y - 3, width: 6, height: 6)), with: .color(accent))
                            }
                        }

                        let sx = xAt(idx)
                        let sy = yAt(pts[idx].1)
                        var marker = Path()
                        marker.move(to: CGPoint(x: sx, y: 0))
                        marker.addLine(to: CGPoint(x: sx, y: size.height))
                        context.stroke(marker, with: .color(accent.opacity(0.4)), lineWidth: 1)
                        context.fill(Path(ellipseIn: CGRect(x: sx - 7, y: sy - 7, width: 14, height: 14)), with: .color(accent))
                        context.fill(Path(ellipseIn: CGRect(x: sx - 3.5, y: sy - 3.5, width: 7, height: 7)), with: .color(.white))
                    }
                    .contentShape(Rectangle())
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { value in
                                let ratio = (value.location.x - 12) / max(1, w - 24)
                                let q = min(max(Int((ratio * CGFloat(pts.count - 1)).rounded()), 0), pts.count - 1)
                                if q != selectedIndex {
                                    Haptics.play(0)
                                    selectedIndex = q
                                }
                            }
                    )
                }
                .frame(height: 220)
            }
        }
        .onAppear {
            selectedIndex = max(0, pts.count - 1)
            progress = 0
            withAnimation(.easeInOut(duration: 0.7)) {
                progress = 1
            }
        }
        .onChange(of: pts.count) { _, _ in
            selectedIndex = max(0, pts.count - 1)
            progress = 0
            withAnimation(.easeInOut(duration: 0.6)) {
                progress = 1
            }
        }
    }
}

struct StatsView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.colorScheme) private var colorScheme
    let onOpenReview: (Int) -> Void
    let onAddEntry: () -> Void

    @State private var metric = "cons"

    private var car: Car? { st.selectedCar }

    var body: some View {
        Group {
            if let car {
                content(for: car)
            } else {
                ContentUnavailableView("Kein Auto", systemImage: "car.fill", description: Text("noch kein Auto da ¬_¬"))
            }
        }
    }

    @ViewBuilder
    private func content(for car: Car) -> some View {
        let allEntries = st.entries
        let calFactor = st.calFactor(carId: car.id)
        let manualDailyKm = st.dailyKmOverrideValue()
        let smartOn = st.debugSmartAnalysis
        let s = calc(car: car, all: allEntries, dailyKmOverride: manualDailyKm, calFactor: calFactor)
        let analysis = smartOn ? analyzeFuel(
            car: car,
            all: allEntries,
            dailyKmOverride: manualDailyKm,
            calFactor: calFactor,
            calibratedEntryId: st.calEntryId(carId: car.id),
            useSmartAvg: true
        ) : nil

        let data: [(Int64, Double)] = {
            switch metric {
            case "cons": return s.cons
            case "ppl": return filterPriceChanges(s.ppl)
            case "cost": return s.monthly
            default: return s.kms
            }
        }()
        let chartUnit: String
        let chartTitle: String
        switch metric {
        case "cons": chartUnit = consUnit(car); chartTitle = "Verbrauch"
        case "ppl": chartUnit = priceUnit(car); chartTitle = priceLabel(car)
        case "cost": chartUnit = "€"; chartTitle = "Kosten pro Monat"
        default: chartUnit = "km"; chartTitle = "Kilometerstand"
        }

        let fmt: (Double?, String, Int) -> String = { v, u, d in
            v.map { "\(f($0, d)) \(u)" } ?? "-"
        }
        let ev = isElectric(car)
        let nextRefuelText: String = {
            if let analysis {
                guard let rf = analysis.refuelNowKm else { return "-" }
                if rf <= 0 { return ev ? "Jetzt laden!" : "Jetzt tanken!" }
                let dStr = analysis.refuelDate.map { "\nca. \(dt($0))" } ?? ""
                return "in ~\(f(rf, 0)) km" + dStr
            }
            return s.refuel.map { "in ~\(f(max(0, $0), 0)) km" } ?? "-"
        }()
        let emptyText: String = {
            if let analysis {
                let r = analysis.remNowKm.map { "in ~\(f(max(0, $0), 0)) km" } ?? "-"
                let d = analysis.emptyDate.map { "\nca. \(dt($0))" } ?? ""
                return r + d
            }
            let days = (s.rem != nil && s.perDay > 0)
                ? "\nca. \(dt(nowMillis() + Int64(s.rem! / s.perDay * Double(MS_PER_DAY))))"
                : ""
            return (s.rem.map { "in ~\(f(max(0, $0), 0)) km" } ?? "-") + days
        }()

        let calSuffix = calFactor != 1.0 ? " (Kal.)" : ""
        let avgPpl = s.ppl.isEmpty ? nil : s.ppl.reduce(0.0) { $0 + $1.1 } / Double(s.ppl.count)
        let cards: [(String, String, String)] = [
            (smartOn ? "Ø Verbrauch (gew.)" : "Ø Verbrauch", fmt(analysis?.smartAvg ?? s.avg, consUnit(car), 2), "cons"),
            ("Letzter Verbrauch", fmt(s.cons.last?.1, consUnit(car), 2), "cons"),
            ("Ø \(priceLabel(car))", fmt(avgPpl, priceUnit(car), 3), "ppl"),
            ("Kosten gesamt", fmt(s.total, "€", 2), "cost"),
            ("Kosten pro km", fmt(s.perKm, "€", 2), "cost"),
            ("Kilometerstand", "\(f(Double(curKm(car, allEntries)), 0)) km", "km"),
            ("Gesamtstrecke", "\(f(Double(s.dist), 0)) km", "km"),
            ((smartOn ? (ev ? "Nächstes Laden*" : "Nächstes Tanken*") : (ev ? "Nächstes Laden" : "Nächstes Tanken")) + calSuffix, nextRefuelText, "km"),
            ((smartOn ? (ev ? "Akku leer ca.*" : "Tank leer ca.*") : (ev ? "Akku leer ca." : "Tank leer ca.")) + calSuffix, emptyText, "km")
        ]
        let autoReview = st.activeReviewYear(car: car, allEntries: allEntries).flatMap { calcYearReview(car, allEntries, year: $0) }

        ZStack(alignment: .bottomTrailing) {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let autoReview {
                        YearReviewBanner(car: car, review: autoReview) { onOpenReview(autoReview.year) }
                    }
                    Text(chartTitle)
                        .font(.subheadline.weight(.medium))
                        .foregroundColor(.secondary)
                    LineChartView(
                        pts: data,
                        unit: chartUnit,
                        formatX: metric == "ppl" ? { formatTimeOrDate($0) } : dt
                    )

                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        ForEach(Array(cards.enumerated()), id: \.offset) { _, card in
                            StatCardView(title: card.0, value: card.1, active: metric == card.2) {
                                Haptics.play(0)
                                metric = card.2
                            }
                        }
                    }
                }
                .padding(16)
                .padding(.bottom, 88)
            }
            .refreshable {
                if st.canSync() { _ = await st.syncNow() }
            }

            Button {
                Haptics.play(0)
                onAddEntry()
            } label: {
                Image(systemName: "plus")
                    .font(.title2.bold())
                    .foregroundColor(.white)
                    .frame(width: 56, height: 56)
                    .background(CarfooColors.primaryLight)
                    .clipShape(Circle())
                    .shadow(radius: 4, y: 2)
            }
            .padding(.trailing, 20)
            .padding(.bottom, 20)
        }
    }
}

private struct StatCardView: View {
    let title: String
    let value: String
    let active: Bool
    let action: () -> Void
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let accent = CarfooColors.primary(colorScheme)
        Button(action: action) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.caption)
                    .foregroundColor(active ? accent : .secondary)
                    .multilineTextAlignment(.leading)
                Text(value)
                    .font(.headline)
                    .foregroundColor(.primary)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, minHeight: 68, alignment: .topLeading)
            .padding(12)
            .background(active ? accent.opacity(0.14) : Color(.secondarySystemBackground))
            .overlay(
                RoundedRectangle(cornerRadius: 14)
                    .stroke(active ? accent : .clear, lineWidth: 1.5)
            )
            .clipShape(RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }
}
