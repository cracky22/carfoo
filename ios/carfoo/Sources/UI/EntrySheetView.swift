import SwiftUI
import UIKit
import Vision

private let entryTypeIDs = ["fuel", "reading", "expense"]

struct EntrySheetView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.dismiss) private var dismiss

    let car: Car
    let edit: Entry?

    @State private var typeIndex: Int
    @State private var km: String
    @State private var lit: String
    @State private var tot: String
    @State private var ppl: String
    @State private var cat: String
    @State private var note: String
    @State private var full: Bool
    @State private var useSoc: Bool
    @State private var socStart: Double
    @State private var socEnd: Double
    @State private var selectedFuel: String
    @State private var date: Date
    @State private var showCamera = false
    @State private var confirmDelete = false

    private var ev: Bool { isElectric(car) }

    init(car: Car, edit: Entry?) {
        self.car = car
        self.edit = edit
        let isEv = isElectric(car)
        let tIdx: Int
        switch edit?.type {
        case "reading": tIdx = 1
        case "expense": tIdx = 2
        default: tIdx = 0
        }
        _typeIndex = State(initialValue: tIdx)
        _km = State(initialValue: edit.map { "\($0.km)" } ?? "")
        _lit = State(initialValue: (edit != nil && edit!.liters > 0) ? f(edit!.liters) : "")
        _tot = State(initialValue: (edit != nil && edit!.total > 0) ? f(edit!.total) : "")
        _ppl = State(initialValue: "")
        let cats = expenseCatsForCar(car)
        _cat = State(initialValue: (edit?.cat.isEmpty == false ? edit!.cat : cats.first) ?? "Sonstiges")
        _note = State(initialValue: edit?.note ?? "")
        _full = State(initialValue: edit?.full ?? true)
        _useSoc = State(initialValue: isEv && edit?.socStart != nil && edit?.socEnd != nil)
        _socStart = State(initialValue: Double(edit?.socStart ?? 20))
        _socEnd = State(initialValue: Double(edit?.socEnd ?? 80))
        _selectedFuel = State(initialValue: (edit?.fuel.isEmpty == false ? edit!.fuel : car.fuel))
        _date = State(initialValue: edit.map { dateFromMillis($0.date) } ?? Date())
    }

    private var fuelOptions: [String] {
        var opts = allowedFuelsForCar(car)
        if let existing = edit?.fuel, !existing.isEmpty, !opts.contains(existing) {
            opts.append(existing)
        }
        return opts
    }

    private var expenseCats: [String] {
        var opts = expenseCatsForCar(car)
        if let existing = edit?.cat, !existing.isEmpty, !opts.contains(existing) {
            opts.append(existing)
        }
        return opts
    }

    private var resolvedFuel: (Double, Double)? {
        let l = parseDoubleInput(lit)
        let t = parseDoubleInput(tot)
        let p = parseDoubleInput(ppl)
        if let l, let t { return (l, t) }
        if let l, let p { return (l, l * p) }
        if let t, let p, p > 0 { return (t / p, t) }
        return nil
    }

    private var isValid: Bool {
        guard Int(km.trimmingCharacters(in: .whitespacesAndNewlines)) != nil else { return false }
        switch typeIndex {
        case 0: return (resolvedFuel?.0 ?? 0) > 0
        case 1: return true
        default: return parseDoubleInput(tot) != nil
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Typ", selection: $typeIndex) {
                        Text(actionLabel(car)).tag(0)
                        Text("Ablesung").tag(1)
                        Text("Ausgabe").tag(2)
                    }
                    .pickerStyle(.segmented)

                    HStack {
                        TextField("Kilometerstand", text: $km)
                            .keyboardType(.numberPad)
                        Button {
                            Haptics.play(0)
                            showCamera = true
                        } label: {
                            Image(systemName: "camera.fill")
                        }
                        .buttonStyle(.borderless)
                    }

                    DatePicker("Datum", selection: $date, displayedComponents: .date)
                }

                if typeIndex == 0 {
                    Section(ev ? "Ladevorgang" : "Tankvorgang") {
                        if fuelOptions.count > 1 {
                            Picker("Kraftstoff", selection: $selectedFuel) {
                                ForEach(fuelOptions, id: \.self) { opt in
                                    Text(opt).tag(opt)
                                }
                            }
                        }
                        TextField(ev ? "Geladen (kWh)" : "Getankt (Liter)", text: $lit)
                            .keyboardType(.decimalPad)
                        TextField("Gesamtpreis (€)", text: $tot)
                            .keyboardType(.decimalPad)
                        TextField("\(priceLabel(car)) (€)", text: $ppl)
                            .keyboardType(.decimalPad)

                        if ev {
                            Toggle("Ladestand angeben (%)", isOn: $useSoc)
                            if useSoc {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text("Start: \(Int(socStart)) %")
                                        .font(.caption)
                                    Slider(value: $socStart, in: 0...100, step: 1) { _ in
                                        if socStart > socEnd { socEnd = socStart }
                                    }
                                    Text("Ziel: \(Int(socEnd)) %")
                                        .font(.caption)
                                    Slider(value: $socEnd, in: 0...100, step: 1) { _ in
                                        if socEnd < socStart { socStart = socEnd }
                                        full = Int(socEnd) >= 100
                                    }
                                }
                            }
                        }

                        Toggle(isOn: $full) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(ev ? "Voll geladen" : "Voll getankt")
                                Text(
                                    full
                                        ? (ev ? "Akku wurde auf 100 % geladen." : "Tank wurde voll gefüllt.")
                                        : (ev ? "Verbrauch ab nächster Vollladung" : "Verbrauch ab nächster Volltankung")
                                )
                                .font(.caption)
                                .foregroundColor(.secondary)
                            }
                        }
                        .onChange(of: full) { _, next in
                            if ev && useSoc && next { socEnd = 100 }
                        }

                        if let fuel = resolvedFuel, fuel.0 > 0 {
                            Text("= \(f(fuel.1 / fuel.0, 3)) \(priceUnit(car)) · \(f(fuel.0)) \(energyUnit(car)) · \(f(fuel.1)) €")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        } else {
                            Text("Zwei der drei Werte genügen.")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }
                } else if typeIndex == 2 {
                    Section("Ausgabe") {
                        Picker("Kategorie", selection: $cat) {
                            ForEach(expenseCats, id: \.self) { c in
                                Text(c).tag(c)
                            }
                        }
                        TextField("Kosten (€)", text: $tot)
                            .keyboardType(.decimalPad)
                        TextField("Notiz", text: $note)
                    }
                }

                if edit != nil {
                    Section {
                        Button("Eintrag löschen", role: .destructive) {
                            Haptics.play(3)
                            confirmDelete = true
                        }
                    }
                }
            }
            .navigationTitle(edit == nil ? "Neuer Eintrag" : "Eintrag bearbeiten")
            .onAppear {
                if km.isEmpty {
                    km = "\(curKm(car, st.entries))"
                }
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Abbrechen") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Speichern") {
                        saveEntry()
                    }
                    .disabled(!isValid)
                }
            }
            .sheet(isPresented: $showCamera) {
                OdometerCameraPicker { image in
                    recognizeOdometerDigits(in: image) { digits in
                        km = digits
                        Haptics.play(1)
                    }
                }
            }
            .confirmationDialog("Eintrag löschen?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Löschen", role: .destructive) {
                    if var del = edit {
                        del.del = true
                        st.upsert(del)
                        st.trySync()
                        Haptics.play(2)
                    }
                    dismiss()
                }
                Button("Abbrechen", role: .cancel) {}
            }
        }
    }

    private func saveEntry() {
        guard let kmVal = Int(km.trimmingCharacters(in: .whitespacesAndNewlines)) else { return }
        let fuel = resolvedFuel
        let expTotal = parseDoubleInput(tot)

        var saved = edit ?? Entry(carId: car.id, type: "fuel", km: 0)
        saved.type = entryTypeIDs[typeIndex]
        saved.date = millisFromDate(date)
        saved.km = kmVal
        saved.liters = typeIndex == 0 ? (fuel?.0 ?? 0.0) : 0.0
        saved.total = typeIndex == 0 ? (fuel?.1 ?? 0.0) : (typeIndex == 2 ? (expTotal ?? 0.0) : 0.0)
        saved.fuel = typeIndex == 0 ? selectedFuel : ""
        saved.cat = typeIndex == 2 ? cat : ""
        saved.note = typeIndex == 2 ? note : ""
        saved.full = typeIndex == 0 ? full : true
        if typeIndex == 0 && ev && useSoc {
            let s = min(max(Int(socStart.rounded()), 0), 100)
            let e = min(max(Int(socEnd.rounded()), s), 100)
            saved.socStart = s
            saved.socEnd = e
        } else {
            saved.socStart = nil
            saved.socEnd = nil
        }

        st.upsert(saved)
        var nextCar = car
        if kmVal > nextCar.km { nextCar.km = kmVal }
        if let remUpdated = applyExpenseToReminders(nextCar, saved) {
            nextCar = remUpdated
        }
        if nextCar != car {
            st.upsert(nextCar)
        }
        ReminderNotifier.checkAndNotify(cars: st.cars, entries: st.entries)
        st.trySync()
        Haptics.play(1)
        dismiss()
    }
}

private func recognizeOdometerDigits(in image: UIImage, completion: @escaping (String) -> Void) {
    guard let cgImage = image.cgImage else { return }
    let request = VNRecognizeTextRequest { req, _ in
        guard let obs = req.results as? [VNRecognizedTextObservation] else { return }
        let fullText = obs.compactMap { $0.topCandidates(1).first?.string }.joined(separator: " ")
        let regex = try? NSRegularExpression(pattern: "\\d[\\d .,]{2,}\\d")
        let ns = fullText as NSString
        let matches = regex?.matches(in: fullText, range: NSRange(location: 0, length: ns.length)) ?? []
        let best = matches
            .map { ns.substring(with: $0.range).filter(\.isNumber) }
            .filter { (3...7).contains($0.count) }
            .max(by: { $0.count < $1.count })
        if let best {
            DispatchQueue.main.async { completion(best) }
        }
    }
    request.recognitionLevel = .accurate
    DispatchQueue.global(qos: .userInitiated).async {
        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        try? handler.perform([request])
    }
}

private struct OdometerCameraPicker: UIViewControllerRepresentable {
    @Environment(\.dismiss) private var dismiss
    let onImage: (UIImage) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = UIImagePickerController.isSourceTypeAvailable(.camera) ? .camera : .photoLibrary
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {}

    final class Coordinator: NSObject, UINavigationControllerDelegate, UIImagePickerControllerDelegate {
        let parent: OdometerCameraPicker
        init(_ parent: OdometerCameraPicker) { self.parent = parent }

        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            if let img = info[.originalImage] as? UIImage {
                parent.onImage(img)
            }
            parent.dismiss()
        }

        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            parent.dismiss()
        }
    }
}
