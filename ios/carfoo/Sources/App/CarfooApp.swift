import SwiftUI

enum AppTab: Hashable {
    case timeline, stations, stats, cars, settings
}

@main
struct CarfooApp: App {
    @StateObject private var store = Store()
    @State private var showSplash = true

    var body: some Scene {
        WindowGroup {
            ZStack {
                RootView()
                    .environmentObject(store)
                if showSplash {
                    SplashOverlay {
                        withAnimation(.easeOut(duration: 0.25)) {
                            showSplash = false
                        }
                    }
                    .transition(.opacity)
                    .zIndex(10)
                }
            }
            .tint(CarfooColors.primaryLight)
        }
    }
}

private struct SplashOverlay: View {
    let onFinished: () -> Void
    @State private var scale: CGFloat = 0.84
    @State private var opacity: Double = 1.0

    var body: some View {
        ZStack {
            Color(.systemBackground).ignoresSafeArea()
            ZStack {
                Circle()
                    .fill(CarfooColors.primaryLight)
                    .frame(width: 108, height: 108)
                Image(systemName: "car.fill")
                    .font(.system(size: 48))
                    .foregroundColor(.white)
            }
            .scaleEffect(scale)
            .opacity(opacity)
        }
        .onAppear {
            withAnimation(.easeOut(duration: 0.18)) {
                scale = 1.0
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.28) {
                withAnimation(.easeIn(duration: 0.26)) {
                    scale = 2.2
                    opacity = 0.0
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.28) {
                    onFinished()
                }
            }
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var st: Store
    @State private var tab: AppTab = .timeline
    @State private var showOnboarding = false
    @State private var showNewEntry = false
    @State private var editingEntry: Entry? = nil
    @State private var reminderCar: Car? = nil
    @State private var reviewYear: Int? = nil
    @State private var showDebug = false
    @State private var tapCount = 0
    @State private var lastTap: Int64 = 0

    private var car: Car? { st.selectedCar }
    private var fuelApiActive: Bool { st.canUseFuelApi() }

    var body: some View {
        Group {
            if showOnboarding {
                OnboardingView {
                    showOnboarding = false
                    tab = st.activeCars.isEmpty ? .cars : .timeline
                }
            } else {
                mainTabs
            }
        }
        .onAppear {
            showOnboarding = st.needsOnboarding()
            if st.activeCars.isEmpty { tab = .cars }
            ReminderNotifier.checkAndNotify(cars: st.cars, entries: st.entries)
            st.trySync()
        }
        .onChange(of: car?.id) { _, _ in
            if let car { st.syncProviderForCar(car) }
        }
        .onChange(of: fuelApiActive) { _, active in
            if !active && tab == .stations { tab = .timeline }
        }
        .sheet(isPresented: $showNewEntry) {
            if let car {
                EntrySheetView(car: car, edit: nil)
            }
        }
        .sheet(item: $editingEntry) { entry in
            if let car {
                EntrySheetView(car: car, edit: entry)
            }
        }
        .sheet(item: $reminderCar) { rc in
            let fresh = st.cars.first(where: { $0.id == rc.id }) ?? rc
            RemindersSheetView(car: fresh)
        }
        .sheet(item: Binding(
            get: { reviewYear.map { ReviewYearBox(year: $0) } },
            set: { reviewYear = $0?.year }
        )) { box in
            if let car {
                YearReviewSheetView(car: car, initialYear: box.year)
            }
        }
        .sheet(isPresented: $showDebug) {
            DebugSheetView(car: car)
        }
    }

    private var mainTabs: some View {
        VStack(spacing: 0) {
            if tab == .timeline || tab == .stations || tab == .stats {
                topBar
            }
            if st.syncing {
                ProgressView()
                    .progressViewStyle(.linear)
            }
            TabView(selection: $tab) {
                TimelineViewScreen(
                    onEdit: { editingEntry = $0 },
                    onOpenReminders: { if let car { reminderCar = car } },
                    onOpenReview: { reviewYear = $0 },
                    onAddEntry: { showNewEntry = true }
                )
                .tabItem { Label("Verlauf", systemImage: "point.topleft.down.curvedto.point.bottomright.up") }
                .tag(AppTab.timeline)

                if fuelApiActive {
                    let isEv = st.fuelApiProvider == PROVIDER_OPENCHARGEMAP
                    StationsView()
                        .tabItem {
                            Label(
                                isEv ? "Laden" : "Tanken",
                                systemImage: isEv ? "ev.charger.fill" : "fuelpump.fill"
                            )
                        }
                        .tag(AppTab.stations)
                }

                StatsView(
                    onOpenReview: { reviewYear = $0 },
                    onAddEntry: { showNewEntry = true }
                )
                .tabItem { Label("Statistik", systemImage: "chart.xyaxis.line") }
                .tag(AppTab.stats)

                CarsView(onReminders: { reminderCar = $0 })
                    .tabItem { Label("Autos", systemImage: "car.fill") }
                    .tag(AppTab.cars)

                SettingsView(car: car, onOpenReview: { reviewYear = $0 })
                    .tabItem { Label("Einstellungen", systemImage: "gearshape.fill") }
                    .tag(AppTab.settings)
            }
        }
    }

    private var topBar: some View {
        let km = car.map { curKm($0, st.entries) } ?? 0
        let enabledRems: [Reminder] = car?.reminders.filter { $0.enabled } ?? []
        let alertCount: Int = enabledRems.filter { rem in
            let u = evalReminder(rem, currentKm: km).urgency
            return u == .overdue || u == .dueSoon
        }.count

        return HStack {
            Menu {
                ForEach(st.activeCars) { c in
                    Button {
                        Haptics.play(0)
                        tapCount = 0
                        st.sel = c.id
                        st.pref()
                    } label: {
                        if c.id == car?.id {
                            Label(c.name, systemImage: "checkmark")
                        } else {
                            Text(c.name)
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(car?.name ?? "Kein Auto")
                            .font(.headline)
                            .foregroundColor(.primary)
                        Text("\(car.map(carFuelSummary) ?? "") · \(f(Double(km), 0)) km")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Image(systemName: "chevron.down")
                        .font(.caption.bold())
                        .foregroundColor(.secondary)
                }
                .contentShape(Rectangle())
            }
            .simultaneousGesture(
                TapGesture().onEnded {
                    let now = nowMillis()
                    let next = (now - lastTap <= 1500) ? tapCount + 1 : 1
                    lastTap = now
                    if next >= 10 {
                        tapCount = 0
                        Haptics.play(1)
                        showDebug = true
                    } else {
                        tapCount = next
                    }
                }
            )

            Spacer()

            if let car {
                Button {
                    Haptics.play(0)
                    reminderCar = car
                } label: {
                    ZStack(alignment: .topTrailing) {
                        Image(systemName: alertCount > 0 ? "bell.badge.fill" : "bell")
                            .font(.title3)
                            .foregroundColor(alertCount > 0 ? CarfooColors.orange : .primary)
                        if alertCount > 0 {
                            Text("\(alertCount)")
                                .font(.caption2.bold())
                                .foregroundColor(.white)
                                .padding(.horizontal, 5)
                                .padding(.vertical, 1)
                                .background(Color.red)
                                .clipShape(Capsule())
                                .offset(x: 8, y: -6)
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
    }
}

private struct ReviewYearBox: Identifiable {
    let year: Int
    var id: Int { year }
}
