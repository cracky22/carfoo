import SwiftUI

struct OnboardingView: View {
    @EnvironmentObject private var st: Store
    let onFinished: () -> Void

    @State private var step = 0
    @State private var createdCarId: String? = nil
    @State private var carName = ""
    @State private var carFuel = FUELS[0]
    @State private var canUseE10 = false
    @State private var carTank = ""
    @State private var carKm = ""

    @State private var pw = ""
    @State private var syncBusy = false
    @State private var syncMsg = ""
    @State private var syncOk = false

    private var draftIsElectric: Bool { carFuel == ELECTRIC_FUEL }
    private var suggestedProvider: FuelProvider {
        fuelProviderById(draftIsElectric ? PROVIDER_OPENCHARGEMAP : PROVIDER_TANKERKOENIG)
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                if step > 0 {
                    Button { step -= 1 } label: {
                        Image(systemName: "chevron.left")
                    }
                } else {
                    Color.clear.frame(width: 24, height: 24)
                }
                Spacer()
                HStack(spacing: 8) {
                    ForEach(0..<3, id: \.self) { i in
                        Capsule()
                            .fill(i == step ? Color.accentColor : Color.secondary.opacity(0.3))
                            .frame(width: i == step ? 24 : 6, height: 6)
                    }
                }
                Spacer()
                if step < 2 {
                    Button("Überspringen") { finish() }
                        .font(.subheadline)
                } else {
                    Color.clear.frame(width: 80, height: 24)
                }
            }
            .padding()

            TabView(selection: $step) {
                welcomeStep.tag(0)
                carStep.tag(1)
                extrasStep.tag(2)
            }
            .tabViewStyle(.page(indexDisplayMode: .never))

            VStack(spacing: 8) {
                if step == 0 {
                    Button("Los geht's") { step = 1 }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                        .frame(maxWidth: .infinity)
                    Button("Bereits Nutzer? Sync einrichten") {
                        st.useBackend = true
                        st.pref()
                        step = 2
                    }
                } else if step == 1 {
                    Button("Weiter") {
                        saveCarIfPresent()
                        step = 2
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                    .frame(maxWidth: .infinity)
                    .disabled(carName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    Button("Später anlegen") { step = 2 }
                } else {
                    Button("Fertig") { finish() }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                        .frame(maxWidth: .infinity)
                }
            }
            .padding()
        }
    }

    private var welcomeStep: some View {
        VStack(spacing: 20) {
            ZStack {
                Circle().fill(CarfooColors.primaryLight).frame(width: 96, height: 96)
                Image(systemName: "car.fill").font(.system(size: 44)).foregroundColor(.white)
            }
            Text("Willkommen bei carfoo")
                .font(.title.bold())
                .multilineTextAlignment(.center)
            Text("Verbrauch, Kosten und Reichweite im Blick - lokal auf dem Gerät oder mit Cloud.")
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(32)
    }

    private var carStep: some View {
        Form {
            Section("Erstes Auto anlegen") {
                TextField("Name (z. B. Audi A1)", text: $carName)
                Picker("Kraftstoff", selection: $carFuel) {
                    ForEach(FUELS, id: \.self) { f in Text(f).tag(f) }
                }
                .onChange(of: carFuel) { _, next in
                    if next != "Super E5" { canUseE10 = false }
                }
                if carFuel == "Super E5" {
                    Toggle("Kann auch Super E10 tanken", isOn: $canUseE10)
                }
                TextField(draftIsElectric ? "Akkugröße (kWh)" : "Tankgröße (Liter)", text: $carTank)
                    .keyboardType(.decimalPad)
                TextField("Aktueller Kilometerstand", text: $carKm)
                    .keyboardType(.numberPad)
            }
        }
    }

    private var extrasStep: some View {
        Form {
            Section("Backend-Sync (optional)") {
                Toggle("Backend-Sync", isOn: Binding(
                    get: { st.useBackend },
                    set: { st.useBackend = $0; st.pref() }
                ))
                if st.useBackend {
                    TextField("Server-Adresse", text: Binding(
                        get: { st.url },
                        set: { st.url = $0; st.pref() }
                    ))
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    TextField("Benutzer", text: Binding(
                        get: { st.user },
                        set: { st.user = $0; st.pref() }
                    ))
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    SecureField("Passwort", text: $pw)
                    Button(syncBusy ? "Verbinde…" : (syncOk ? "Verbunden" : "Anmelden & Sync")) {
                        Task {
                            syncBusy = true
                            syncOk = false
                            syncMsg = "Verbinde…"
                            do {
                                if !pw.isEmpty || st.token.isEmpty { try await st.login(pw: pw) }
                                try await st.sync()
                                syncOk = true
                                syncMsg = "Synchronisiert"
                                if st.sel.isEmpty, let first = st.activeCars.first {
                                    st.sel = first.id
                                    st.pref()
                                }
                            } catch {
                                syncMsg = "Fehler: \(error.localizedDescription)"
                            }
                            syncBusy = false
                        }
                    }
                    .disabled(syncBusy || st.user.isEmpty)
                    if !syncMsg.isEmpty {
                        Text(syncMsg).font(.caption).foregroundColor(syncOk ? .accentColor : .secondary)
                    }
                }
            }

            Section(suggestedProvider.isElectric ? "Ladestationen-API (optional)" : "Tankstellen-API (optional)") {
                Toggle(suggestedProvider.label, isOn: Binding(
                    get: { st.useFuelApi },
                    set: {
                        st.useFuelApi = $0
                        st.fuelApiProvider = suggestedProvider.id
                        st.pref()
                    }
                ))
                if st.useFuelApi {
                    if let url = URL(string: suggestedProvider.registerUrl) {
                        Link("API-Key registrieren", destination: url)
                    }
                    SecureField(suggestedProvider.keyHint, text: Binding(
                        get: { st.fuelApiKeyFor(suggestedProvider.id) },
                        set: { st.setFuelApiKeyFor(suggestedProvider.id, key: $0) }
                    ))
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                }
            }
        }
    }

    private func saveCarIfPresent() {
        let trimmed = carName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        var next = createdCarId.flatMap { id in st.cars.first { $0.id == id } } ?? Car(name: "", fuel: "", tank: 0, km: 0)
        next.name = trimmed
        next.fuel = carFuel
        next.canUseE10 = (carFuel == "Super E5") ? canUseE10 : false
        next.tank = parseDoubleInput(carTank) ?? 0.0
        next.km = Int(carKm) ?? 0
        next.del = false
        createdCarId = next.id
        st.upsert(next)
        st.sel = next.id
        st.fuelApiProvider = defaultFuelProviderFor(next)
        st.pref()
    }

    private func finish() {
        Haptics.play(1)
        st.pref()
        st.completeOnboarding()
        onFinished()
    }
}
