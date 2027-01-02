import SwiftUI

struct CarsView: View {
    @EnvironmentObject private var st: Store
    let onReminders: (Car) -> Void

    @State private var editingCar: Car? = nil
    @State private var showNew = false

    var body: some View {
        NavigationStack {
            List {
                ForEach(st.activeCars) { c in
                    HStack(spacing: 12) {
                        Image(systemName: isElectric(c) ? "bolt.car.fill" : "car.fill")
                            .font(.title2)
                            .foregroundColor(.accentColor)
                            .frame(width: 32)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(c.name)
                                .font(.headline)
                            Text("\(carFuelSummary(c)) · \(capacityShort(c)) \(f(c.tank, 0)) \(energyUnit(c)) · \(f(Double(curKm(c, st.entries)), 0)) km")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                            let rc = c.reminders.filter(\.enabled).count
                            if rc > 0 {
                                Text("\(rc) aktive Erinnerung\(rc == 1 ? "" : "en")")
                                    .font(.caption)
                                    .foregroundColor(.accentColor)
                            }
                        }
                        Spacer()
                        Button {
                            Haptics.play(0)
                            onReminders(c)
                        } label: {
                            Image(systemName: "bell")
                                .foregroundColor(.primary)
                        }
                        .buttonStyle(.borderless)
                    }
                    .contentShape(Rectangle())
                    .onTapGesture {
                        Haptics.play(0)
                        editingCar = c
                    }
                }
                Button {
                    Haptics.play(0)
                    showNew = true
                } label: {
                    Label("Auto hinzufügen", systemImage: "plus")
                }
            }
            .navigationTitle("Autos")
            .sheet(isPresented: $showNew) {
                CarEditorSheet(car: nil, onDelete: nil) { newCar in
                    st.upsert(newCar)
                    if st.sel.isEmpty {
                        st.sel = newCar.id
                        st.pref()
                    }
                    st.trySync()
                }
            }
            .sheet(item: $editingCar) { car in
                CarEditorSheet(car: car, onDelete: {
                    var del = car
                    del.del = true
                    st.upsert(del)
                    st.trySync()
                }) { updated in
                    st.upsert(updated)
                    st.trySync()
                }
            }
        }
    }
}

struct CarEditorSheet: View {
    @Environment(\.dismiss) private var dismiss
    let car: Car?
    let onDelete: (() -> Void)?
    let onSave: (Car) -> Void

    @State private var name: String
    @State private var fuel: String
    @State private var canUseE10: Bool
    @State private var tank: String
    @State private var km: String

    init(car: Car?, onDelete: (() -> Void)?, onSave: @escaping (Car) -> Void) {
        self.car = car
        self.onDelete = onDelete
        self.onSave = onSave
        _name = State(initialValue: car?.name ?? "")
        _fuel = State(initialValue: car?.fuel ?? FUELS[0])
        _canUseE10 = State(initialValue: car?.canUseE10 ?? false)
        _tank = State(initialValue: car.map { f($0.tank, 0) } ?? "")
        _km = State(initialValue: car.map { "\($0.km)" } ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Fahrzeug") {
                    TextField("Name (z. B. Audi A1)", text: $name)
                    Picker("Kraftstoff", selection: $fuel) {
                        ForEach(FUELS, id: \.self) { x in
                            Text(x).tag(x)
                        }
                    }
                    .onChange(of: fuel) { _, next in
                        if next != "Super E5" { canUseE10 = false }
                    }
                    if fuel == "Super E5" {
                        Toggle("Kann auch Super E10 tanken", isOn: $canUseE10)
                    } else if fuel == "Super E10" {
                        Text("Kann automatisch auch Super E5 tanken.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    TextField(fuel == ELECTRIC_FUEL ? "Akkugröße (kWh)" : "Tankgröße (Liter)", text: $tank)
                        .keyboardType(.decimalPad)
                    TextField("Aktueller Kilometerstand", text: $km)
                        .keyboardType(.numberPad)
                }

                if let onDelete {
                    Section {
                        Button("Auto löschen", role: .destructive) {
                            onDelete()
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle(car == nil ? "Neues Auto" : "Auto bearbeiten")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Abbrechen") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Speichern") {
                        var next = car ?? Car(name: "", fuel: "", tank: 0, km: 0)
                        next.name = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        next.fuel = fuel
                        next.canUseE10 = (fuel == "Super E5") ? canUseE10 : false
                        next.tank = parseDoubleInput(tank) ?? 0.0
                        next.km = Int(km.trimmingCharacters(in: .whitespacesAndNewlines)) ?? 0
                        onSave(next)
                        dismiss()
                    }
                    .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}
