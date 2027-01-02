import SwiftUI

private let roadWidth: CGFloat = 64
private let roadHalf: CGFloat = 13

struct RoadBackground: View {
    var body: some View {
        ZStack {
            Rectangle()
                .fill(CarfooColors.roadGray)
                .frame(width: roadHalf * 2)
            Path { path in
                path.move(to: CGPoint(x: roadHalf, y: 0))
                path.addLine(to: CGPoint(x: roadHalf, y: 2000))
            }
            .stroke(style: StrokeStyle(lineWidth: 2.5, dash: [9, 7]))
            .foregroundColor(.white)
            .frame(width: roadHalf * 2)
            .clipped()
        }
        .frame(width: roadWidth)
        .clipped()
    }
}

struct TimelineViewScreen: View {
    @EnvironmentObject private var st: Store
    let onEdit: (Entry) -> Void
    let onOpenReminders: () -> Void
    let onOpenReview: (Int) -> Void
    let onAddEntry: () -> Void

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
        let list = Array(chrono(allEntries.filter { $0.carId == car.id && !$0.del }).reversed())
        let cm = consMap(list)
        let km = curKm(car, allEntries)
        let enabledRems: [Reminder] = car.reminders.filter { $0.enabled }
        let evalRems: [ReminderStatus] = enabledRems.map { r in
            evalReminder(r, currentKm: km)
        }
        let dueRems: [ReminderStatus] = evalRems.filter { st in
            st.urgency == .overdue || st.urgency == .dueSoon
        }
        let autoReview = st.activeReviewYear(car: car, allEntries: allEntries)
            .flatMap { calcYearReview(car, allEntries, year: $0) }

        let grouped = groupByMonth(list)

        ZStack(alignment: .bottomTrailing) {
            ScrollView {
                LazyVStack(spacing: 0) {
                    if let autoReview {
                        YearReviewBanner(car: car, review: autoReview) {
                            onOpenReview(autoReview.year)
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 8)
                    }
                    if !dueRems.isEmpty {
                        ReminderAlertBanner(items: dueRems, onClick: onOpenReminders)
                            .padding(.horizontal, 16)
                            .padding(.bottom, 8)
                    }
                    if list.isEmpty {
                        Text("noch keine Einträge ┗( T﹏T )┛")
                            .foregroundColor(.secondary)
                            .padding(32)
                    }
                    ForEach(grouped, id: \.key) { group in
                        MonthHeaderRow(
                            car: car,
                            month: group.key,
                            entries: group.entries,
                            avgCons: average(group.entries.compactMap { cm[$0.id] })
                        )
                        ForEach(group.entries) { entry in
                            TimelineEntryRow(
                                car: car,
                                entry: entry,
                                cons: cm[entry.id],
                                socRange: resolveEntrySocRange(car: car, entry: entry, allEntries: allEntries)
                            ) {
                                Haptics.play(0)
                                onEdit(entry)
                            }
                            Divider()
                                .padding(.leading, roadWidth / 2 + roadHalf)
                        }
                    }
                }
                .padding(.top, 4)
                .padding(.bottom, 96)
            }
            .refreshable {
                if st.canSync() {
                    let ok = await st.syncNow()
                    if ok { ReminderNotifier.checkAndNotify(cars: st.cars, entries: st.entries) }
                    Haptics.play(ok ? 1 : 2)
                }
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

    private func average(_ vals: [Double]) -> Double? {
        guard !vals.isEmpty else { return nil }
        return vals.reduce(0.0, +) / Double(vals.count)
    }

    private struct MonthGroup {
        let key: String
        let entries: [Entry]
    }

    private func groupByMonth(_ entries: [Entry]) -> [MonthGroup] {
        var order: [String] = []
        var dict: [String: [Entry]] = [:]
        for e in entries {
            let k = formatMonthYear(e.date)
            if dict[k] == nil { order.append(k) }
            dict[k, default: []].append(e)
        }
        return order.map { MonthGroup(key: $0, entries: dict[$0] ?? []) }
    }
}

private struct MonthHeaderRow: View {
    let car: Car
    let month: String
    let entries: [Entry]
    let avgCons: Double?

    var body: some View {
        HStack(spacing: 0) {
            RoadBackground()
                .frame(width: roadWidth)
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(month)
                        .font(.subheadline.weight(.semibold))
                    if let avgCons {
                        Text("Ø \(f(avgCons)) \(consUnit(car))")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                Spacer()
                Text("\(f(entries.reduce(0.0) { $0 + $1.total })) €")
                    .font(.headline)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(Color(.secondarySystemBackground))
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .padding(.leading, -(roadWidth / 2 - roadHalf))
            .padding(.trailing, 16)
            .padding(.vertical, 8)
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

private struct TimelineEntryRow: View {
    let car: Car
    let entry: Entry
    let cons: Double?
    let socRange: SocRange?
    let onClick: () -> Void

    private var badgeColor: Color {
        switch entry.type {
        case "fuel": return CarfooColors.orange
        case "reading": return CarfooColors.pink
        default: return CarfooColors.red
        }
    }

    private var iconName: String {
        switch entry.type {
        case "fuel": return isElectric(car) ? "ev.charger.fill" : "fuelpump.fill"
        case "reading": return "speedometer"
        default: return "wrench.and.screwdriver.fill"
        }
    }

    var body: some View {
        Button(action: onClick) {
            HStack(spacing: 0) {
                ZStack {
                    RoadBackground()
                    Circle()
                        .fill(badgeColor)
                        .frame(width: 36, height: 36)
                        .overlay(
                            Image(systemName: iconName)
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundColor(.white)
                        )
                }
                .frame(width: roadWidth)

                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(titleText)
                            .font(.headline)
                            .foregroundColor(.primary)
                        let kmT = "\(f(Double(entry.km), 0)) km"
                        if entry.type == "fuel" {
                            let consSuffix = cons.map { " · \(f($0)) \(consUnit(car))" } ?? (!entry.full ? " · \(partialLabel(car))" : "")
                            Text(kmT + consSuffix)
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                            let socText = socRange.map { r in
                                " · " + (r.estimated ? "~" : "") + "\(r.start)–\(r.end) %"
                            } ?? ""
                            let unitPrice = entry.liters > 0 ? entry.total / entry.liters : 0
                            Text("\(f(entry.liters)) \(energyUnit(car)) · \(f(unitPrice, 3)) \(priceUnit(car))\(socText)")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                        } else if entry.type == "expense" {
                            Text(kmT + (!entry.note.isEmpty ? " · \(entry.note)" : ""))
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                        } else {
                            Text(kmT)
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                        }
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 2) {
                        if entry.total > 0 {
                            Text("\(f(entry.total)) €")
                                .font(.headline)
                                .foregroundColor(.primary)
                        }
                        Text(dt(entry.date))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                .padding(.vertical, 12)
                .padding(.trailing, 16)
            }
            .fixedSize(horizontal: false, vertical: true)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var titleText: String {
        switch entry.type {
        case "fuel": return fuelLabel(car, entry)
        case "reading": return "Ablesung"
        default: return entry.cat
        }
    }
}
