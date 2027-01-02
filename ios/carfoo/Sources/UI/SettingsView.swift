import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var st: Store
    let car: Car?
    let onOpenReview: (Int) -> Void

    @State private var pw = ""
    @State private var fuelStatus = ""
    @State private var testingFuel = false
    @State private var showFeedback = false
    @State private var syncBusy = false

    private var selectedProvider: FuelProvider { fuelProviderById(st.fuelApiProvider) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Backend nutzen (Sync)", isOn: Binding(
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

                        Button {
                            syncBusy = true
                            st.status = "Verbinde…"
                            Task {
                                do {
                                    if !pw.isEmpty || st.token.isEmpty {
                                        try await st.login(pw: pw)
                                    }
                                    try await st.sync()
                                    st.status = "Synchronisiert"
                                    Haptics.play(1)
                                } catch {
                                    st.status = "Fehler: \(error.localizedDescription)"
                                    Haptics.play(2)
                                }
                                syncBusy = false
                            }
                        } label: {
                            HStack {
                                Text(st.token.isEmpty ? "Anmelden" : "Synchronisieren")
                                Spacer()
                                if syncBusy { ProgressView() }
                            }
                        }
                        .disabled(syncBusy)

                        if !st.status.isEmpty {
                            Text(st.status)
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }
                } header: {
                    Text("Cloud-Sync")
                }

                Section {
                    Toggle("Tank- & Lade-API nutzen", isOn: Binding(
                        get: { st.useFuelApi },
                        set: { st.useFuelApi = $0; st.pref() }
                    ))
                    if st.useFuelApi {
                        Picker("Anbieter", selection: Binding(
                            get: { st.fuelApiProvider },
                            set: { st.fuelApiProvider = $0; fuelStatus = ""; st.pref() }
                        )) {
                            ForEach(FUEL_PROVIDERS) { p in
                                Text(p.label).tag(p.id)
                            }
                        }

                        SecureField(selectedProvider.keyHint, text: Binding(
                            get: { st.fuelApiKeyFor(selectedProvider.id) },
                            set: { st.setFuelApiKeyFor(selectedProvider.id, key: $0) }
                        ))
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()

                        if let regUrl = URL(string: selectedProvider.registerUrl) {
                            Link("API-Key bei \(selectedProvider.label) registrieren", destination: regUrl)
                        }

                        Picker("Suchradius", selection: Binding(
                            get: { st.fuelSearchRadius },
                            set: { st.fuelSearchRadius = $0; st.pref() }
                        )) {
                            ForEach([2, 5, 10, 15, 25], id: \.self) { r in
                                Text("\(r) km").tag(r)
                            }
                        }

                        Button {
                            st.pref()
                            guard !st.fuelApiKeyFor(selectedProvider.id).isEmpty else {
                                fuelStatus = "Bitte zuerst einen API-Key eingeben"
                                return
                            }
                            testingFuel = true
                            fuelStatus = "Teste Verbindung…"
                            Task {
                                do {
                                    fuelStatus = try await st.testFuelApi(provider: selectedProvider.id)
                                    Haptics.play(1)
                                } catch {
                                    fuelStatus = "Fehler: \(error.localizedDescription)"
                                    Haptics.play(2)
                                }
                                testingFuel = false
                            }
                        } label: {
                            HStack {
                                Text(testingFuel ? "Teste…" : "Verbindung testen")
                                Spacer()
                                if testingFuel { ProgressView() }
                            }
                        }
                        .disabled(testingFuel)

                        if !fuelStatus.isEmpty {
                            Text(fuelStatus).font(.caption).foregroundColor(.secondary)
                        }
                    }
                } header: {
                    Text("Tankstellen & Ladesäulen")
                }

                if let car {
                    let years = availableReviewYears(car, st.entries)
                    let defaultYear = yearReviewTarget() ?? years.first ?? Calendar.current.component(.year, from: Date())
                    Section {
                        Button {
                            Haptics.play(0)
                            onOpenReview(defaultYear)
                        } label: {
                            Label("Jahresrückblick \(defaultYear) anzeigen", systemImage: "party.popper.fill")
                        }
                    } footer: {
                        Text("Vom \(yearReviewWindowLabel()) erscheint der Jahresrückblick.")
                    }
                }

                Section {
                    Button {
                        Haptics.play(0)
                        showFeedback = true
                    } label: {
                        Label("Feedback geben", systemImage: "bubble.left.and.exclamationmark.bubble.right")
                    }
                }
            }
            .navigationTitle("Einstellungen")
            .sheet(isPresented: $showFeedback) {
                FeedbackSheetView()
            }
        }
    }
}

struct FeedbackSheetView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.dismiss) private var dismiss

    @State private var isBug = false
    @State private var title = ""
    @State private var bodyText = ""
    @State private var sending = false
    @State private var errorMsg: String? = nil
    @State private var submittedUrl: String? = nil
    @State private var submittedNumber: Int? = nil

    private let repoUrl = "https://github.com/cracky22/carfoo"

    var body: some View {
        NavigationStack {
            Form {
                if let urlStr = submittedUrl {
                    Section {
                        VStack(spacing: 12) {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.system(size: 44))
                                .foregroundColor(.accentColor)
                            Text(submittedNumber.map { "Issue #\($0) erstellt!" } ?? "Feedback gesendet!")
                                .font(.headline)
                            Text("Vielen Dank! Das GitHub-Issue wurde mit dem Tag „\(isBug ? "bug" : "enhancement")“ angelegt.")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                                .multilineTextAlignment(.center)
                            if let u = URL(string: urlStr) {
                                Link("Auf GitHub ansehen", destination: u)
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                    }
                } else {
                    Section("Art des Feedbacks") {
                        Picker("Art", selection: $isBug) {
                            Text("Feature-Wunsch").tag(false)
                            Text("Bugreport").tag(true)
                        }
                        .pickerStyle(.segmented)
                    }
                    Section("Details") {
                        TextField("Titel", text: $title)
                        TextEditor(text: $bodyText)
                            .frame(minHeight: 140)
                    }
                    if !st.canSync() {
                        Section {
                            Text("Für den direkten Versand wird ein aktives Backend-Login benötigt (Einstellungen → Backend nutzen).")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }
                    if let errorMsg {
                        Section {
                            Text(errorMsg).font(.caption).foregroundColor(.red)
                        }
                    }
                    Section {
                        Button {
                            sendFeedback()
                        } label: {
                            HStack {
                                Text(sending ? "Wird gesendet…" : "Absenden")
                                Spacer()
                                if sending { ProgressView() }
                            }
                        }
                        .disabled(sending || !st.canSync() || title.trimmingCharacters(in: .whitespaces).isEmpty || bodyText.trimmingCharacters(in: .whitespaces).isEmpty)

                        if let ghUrl = githubNewIssueURL() {
                            Link("Stattdessen in GitHub öffnen", destination: ghUrl)
                        }
                    }
                }
            }
            .navigationTitle("Feedback geben")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Schließen") { dismiss() }
                }
            }
        }
    }

    private func sendFeedback() {
        sending = true
        errorMsg = nil
        Task {
            do {
                let res = try await st.api.submitFeedback(
                    isBug: isBug,
                    title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                    body: bodyText.trimmingCharacters(in: .whitespacesAndNewlines)
                )
                submittedNumber = res.number
                submittedUrl = res.url ?? "\(repoUrl)/issues"
                Haptics.play(1)
            } catch {
                errorMsg = "Fehler beim Senden: \(error.localizedDescription)"
                Haptics.play(2)
            }
            sending = false
        }
    }

    private func githubNewIssueURL() -> URL? {
        var comps = URLComponents(string: "\(repoUrl)/issues/new")
        comps?.queryItems = [
            URLQueryItem(name: "labels", value: isBug ? "bug" : "enhancement"),
            URLQueryItem(name: "title", value: title.trimmingCharacters(in: .whitespacesAndNewlines)),
            URLQueryItem(name: "body", value: bodyText.trimmingCharacters(in: .whitespacesAndNewlines))
        ]
        return comps?.url
    }
}
