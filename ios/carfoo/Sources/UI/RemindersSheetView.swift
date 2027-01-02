import SwiftUI

struct ReminderAlertBanner: View {
    let items: [ReminderStatus]
    let onClick: () -> Void

    var body: some View {
        let hasOverdue = items.contains { $0.urgency == .overdue }
        Button(action: onClick) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "bell.badge.fill")
                    .foregroundColor(hasOverdue ? .red : CarfooColors.orange)
                    .padding(.top, 2)
                VStack(alignment: .leading, spacing: 3) {
                    Text(hasOverdue ? "Fällige Erinnerungen" : "Bald fällig")
                        .font(.subheadline.bold())
                        .foregroundColor(.primary)
                    ForEach(items) { st in
                        Text("\(st.reminder.title): \(reminderSummary(st))")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                Spacer()
            }
            .padding(14)
            .background(hasOverdue ? Color.red.opacity(0.14) : CarfooColors.orange.opacity(0.16))
            .clipShape(RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
    }
}

struct RemindersSheetView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.dismiss) private var dismiss
    let car: Car

    @State private var editingReminder: Reminder? = nil
    @State private var isNew = false

    private var km: Int { curKm(car, st.entries) }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack {
                        if !car.reminders.contains(where: { $0.kind == "tuv" }) {
                            Button("TÜV") {
                                let lastTuv = st.entries
                                    .filter { $0.carId == car.id && !$0.del && $0.type == "expense" && $0.cat.lowercased() == "tüv" }
                                    .max(by: { $0.date < $1.date })
                                isNew = true
                                editingReminder = defaultTuvReminder(lastDate: lastTuv?.date ?? nowMillis(), lastKm: lastTuv?.km ?? km)
                            }
                            .buttonStyle(.bordered)
                        }
                        if !car.reminders.contains(where: { $0.kind == "oil" }) && !isElectric(car) {
                            Button("Ölwechsel") {
                                let lastOil = st.entries
                                    .filter { $0.carId == car.id && !$0.del && $0.type == "expense" && $0.cat.lowercased() == "ölwechsel" }
                                    .max(by: { $0.date < $1.date })
                                isNew = true
                                editingReminder = defaultOilReminder(lastDate: lastOil?.date ?? nowMillis(), lastKm: lastOil?.km ?? km)
                            }
                            .buttonStyle(.bordered)
                        }
                        Button("Eigene") {
                            isNew = true
                            editingReminder = Reminder(kind: "custom", title: "", months: 12, kmInterval: 0, lastDate: nowMillis(), lastKm: km)
                        }
                        .buttonStyle(.bordered)
                    }
                } header: {
                    Text("Aktueller Stand: \(f(Double(km), 0)) km")
                }

                if car.reminders.isEmpty {
                    Text("Noch keine Erinnerungen eingerichtet.")
                        .foregroundColor(.secondary)
                } else {
                    ForEach(car.reminders) { r in
                        let status = evalReminder(r, currentKm: km)
                        VStack(alignment: .leading, spacing: 8) {
                            Toggle(isOn: Binding(
                                get: { r.enabled },
                                set: { enabled in
                                    let next: [Reminder] = car.reminders.map { item in
                                        guard item.id == r.id else { return item }
                                        var copy = item
                                        copy.enabled = enabled
                                        return copy
                                    }
                                    saveReminders(next)
                                }
                            )) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(r.title).font(.headline)
                                    let parts = [
                                        r.months > 0 ? "alle \(r.months) Mon." : nil,
                                        r.kmInterval > 0 ? "alle \(f(Double(r.kmInterval), 0)) km" : nil
                                    ].compactMap { $0 }.joined(separator: " / ")
                                    if !parts.isEmpty {
                                        Text(parts).font(.caption).foregroundColor(.secondary)
                                    }
                                }
                            }
                            if r.enabled {
                                Text(reminderSummary(status))
                                    .font(.subheadline)
                                    .foregroundColor(status.urgency == .overdue ? .red : (status.urgency == .dueSoon ? CarfooColors.orange : .secondary))
                            }
                            HStack(spacing: 16) {
                                Button("Erledigt") {
                                    Haptics.play(1)
                                    let next = car.reminders.map {
                                        if $0.id == r.id {
                                            var c = $0
                                            c.lastDate = nowMillis()
                                            c.lastKm = km
                                            return c
                                        }
                                        return $0
                                    }
                                    saveReminders(next)
                                }
                                .buttonStyle(.borderless)

                                Button("Bearbeiten") {
                                    isNew = false
                                    editingReminder = r
                                }
                                .buttonStyle(.borderless)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle("Erinnerungen · \(car.name)")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Fertig") { dismiss() }
                }
            }
            .sheet(item: $editingReminder) { rem in
                ReminderEditorSheet(
                    reminder: rem,
                    isNew: isNew,
                    onDelete: isNew ? nil : {
                        saveReminders(car.reminders.filter { $0.id != rem.id })
                    },
                    onSave: { updated in
                        let next = isNew ? car.reminders + [updated] : car.reminders.map { $0.id == updated.id ? updated : $0 }
                        saveReminders(next)
                    }
                )
            }
        }
    }

    private func saveReminders(_ newList: [Reminder]) {
        var nextCar = car
        nextCar.reminders = newList
        st.upsert(nextCar)
        if newList.contains(where: \.enabled) {
            Task {
                _ = await ReminderNotifier.requestPermission()
                ReminderNotifier.checkAndNotify(cars: st.cars, entries: st.entries)
            }
        }
        st.trySync()
    }
}

private struct ReminderEditorSheet: View {
    @Environment(\.dismiss) private var dismiss
    let isNew: Bool
    let onDelete: (() -> Void)?
    let onSave: (Reminder) -> Void

    @State private var base: Reminder
    @State private var title: String
    @State private var months: String
    @State private var kmInt: String
    @State private var lastDate: Date
    @State private var lastKm: String

    init(reminder: Reminder, isNew: Bool, onDelete: (() -> Void)?, onSave: @escaping (Reminder) -> Void) {
        self.isNew = isNew
        self.onDelete = onDelete
        self.onSave = onSave
        _base = State(initialValue: reminder)
        _title = State(initialValue: reminder.title)
        _months = State(initialValue: reminder.months > 0 ? "\(reminder.months)" : "")
        _kmInt = State(initialValue: reminder.kmInterval > 0 ? "\(reminder.kmInterval)" : "")
        _lastDate = State(initialValue: reminder.lastDate > 0 ? dateFromMillis(reminder.lastDate) : Date())
        _lastKm = State(initialValue: (reminder.lastKm > 0 || reminder.lastDate > 0) ? "\(reminder.lastKm)" : "")
    }

    private var mVal: Int { Int(months) ?? 0 }
    private var kVal: Int { Int(kmInt) ?? 0 }

    var body: some View {
        NavigationStack {
            Form {
                Section("Erinnerung") {
                    TextField("Bezeichnung", text: $title)
                    TextField("Intervall (Monate)", text: $months).keyboardType(.numberPad)
                    TextField("Intervall (km)", text: $kmInt).keyboardType(.numberPad)
                    DatePicker("Letzter Termin", selection: $lastDate, displayedComponents: .date)
                    TextField("km-Stand beim letzten Mal", text: $lastKm).keyboardType(.numberPad)
                }
                if let onDelete {
                    Section {
                        Button("Löschen", role: .destructive) {
                            onDelete()
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle(isNew ? "Erinnerung anlegen" : "Bearbeiten")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Abbrechen") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Speichern") {
                        var updated = base
                        updated.title = title.trimmingCharacters(in: .whitespacesAndNewlines)
                        updated.months = mVal
                        updated.kmInterval = kVal
                        updated.lastDate = millisFromDate(lastDate)
                        updated.lastKm = Int(lastKm) ?? 0
                        onSave(updated)
                        dismiss()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || (mVal <= 0 && kVal <= 0))
                }
            }
        }
    }
}
