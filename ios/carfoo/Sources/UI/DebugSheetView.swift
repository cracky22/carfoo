import SwiftUI

struct DebugSheetView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.dismiss) private var dismiss
    let car: Car?

    @State private var calInput = ""
    @State private var pingResult = ""
    @State private var purgeResult = ""
    @State private var confirmPurge = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Analyse & Prognose") {
                    Toggle("Smarte Analyse (gewichtet)", isOn: Binding(
                        get: { st.debugSmartAnalysis },
                        set: { st.setSmartAnalysis($0) }
                    ))
                    TextField("Tages-km Überschreibung", text: Binding(
                        get: { st.debugDailyKmOverride },
                        set: { st.setDailyKmOverride($0) }
                    ))
                    .keyboardType(.decimalPad)
                    Toggle("Jahresrückblick erzwingen", isOn: $st.debugForceReview)
                }

                if let car {
                    let calFactor = st.calFactor(carId: car.id)
                    let analysis = analyzeFuel(
                        car: car,
                        all: st.entries,
                        dailyKmOverride: st.dailyKmOverrideValue(),
                        calFactor: calFactor,
                        calibratedEntryId: st.calEntryId(carId: car.id),
                        useSmartAvg: st.debugSmartAnalysis
                    )
                    Section("Reichweiten-Kalibrierung (\(car.name))") {
                        Text("Faktor: \(f(calFactor, 3))×")
                        if let rem = analysis.remAtLastEntryKm {
                            Text("Restreichweite (letzter Eintrag): \(f(rem, 0)) km")
                        }
                        HStack {
                            TextField("Angezeigte km", text: $calInput)
                                .keyboardType(.decimalPad)
                            Button("Kalibrieren") {
                                guard let reported = parseDoubleInput(calInput),
                                      let last = analysis.lastEntry,
                                      let nf = computeCalibrationFactor(car: car, all: st.entries, reportedRemainingKm: reported, useSmartAvg: st.debugSmartAnalysis) else { return }
                                st.setCalibration(carId: car.id, entryId: last.id, factor: nf, reportedKm: reported)
                                Haptics.play(1)
                            }
                            .disabled(analysis.lastEntry == nil)
                        }
                        Button("Kalibrierung zurücksetzen", role: .destructive) {
                            st.resetCalibration(carId: car.id)
                        }
                    }
                }

                Section("Benachrichtigungen") {
                    Button("Test-Benachrichtigung senden") {
                        Task {
                            _ = await ReminderNotifier.requestPermission()
                            ReminderNotifier.sendTestNotification(car: car, entries: st.entries)
                        }
                    }
                    Button("Dedup zurücksetzen") {
                        ReminderNotifier.clearDedup()
                    }
                }

                if st.useFuelApi {
                    let stats = st.fuelHistoryStats()
                    Section("Tank-API Cache & Historie") {
                        Stepper("Cache: \(st.fuelCacheIntervalMin) min", value: Binding(
                            get: { st.fuelCacheIntervalMin },
                            set: { st.fuelCacheIntervalMin = $0; st.pref() }
                        ), in: 1...60)
                        Text("Historie: \(stats.0) Werte (\(stats.1) Bytes)")
                        Button("Historie leeren", role: .destructive) {
                            _ = st.clearFuelHistory()
                        }
                    }
                }

                Section("Backend & Speicher") {
                    Button("Server anpingen") {
                        Task { pingResult = await st.pingServer() }
                    }
                    if !pingResult.isEmpty {
                        Text(pingResult).font(.caption).foregroundColor(.secondary)
                    }
                    Text("Speichergröße: \(st.storageSizeBytes()) Bytes")
                    Text("Gelöschte Einträge: \(st.cars.filter(\.del).count) Autos / \(st.entries.filter(\.del).count) Einträge")
                    Button("Gelöschte endgültig entfernen", role: .destructive) {
                        confirmPurge = true
                    }
                    if !purgeResult.isEmpty {
                        Text(purgeResult).font(.caption).foregroundColor(.secondary)
                    }
                    ShareLink("JSON exportieren", item: st.rawJson())
                }
            }
            .navigationTitle("Debug-Menü")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Schließen") { dismiss() }
                }
            }
            .confirmationDialog("Wirklich endgültig löschen?", isPresented: $confirmPurge, titleVisibility: .visible) {
                Button("Löschen", role: .destructive) {
                    Task {
                        let (_, msg) = await st.purgeDeleted()
                        purgeResult = msg
                    }
                }
                Button("Abbrechen", role: .cancel) {}
            }
        }
    }
}
