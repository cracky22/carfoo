import SwiftUI
import CoreLocation
import MapKit

final class LocationHelper: NSObject, ObservableObject, CLLocationManagerDelegate {
    private let manager = CLLocationManager()
    @Published var lastCoordinate: CLLocationCoordinate2D?
    @Published var authorizationStatus: CLAuthorizationStatus

    override init() {
        self.authorizationStatus = manager.authorizationStatus
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func request() {
        if manager.authorizationStatus == .notDetermined {
            manager.requestWhenInUseAuthorization()
        } else if manager.authorizationStatus == .authorizedWhenInUse || manager.authorizationStatus == .authorizedAlways {
            manager.requestLocation()
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        DispatchQueue.main.async {
            self.authorizationStatus = manager.authorizationStatus
            if manager.authorizationStatus == .authorizedWhenInUse || manager.authorizationStatus == .authorizedAlways {
                manager.requestLocation()
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        DispatchQueue.main.async {
            self.lastCoordinate = locations.last?.coordinate
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}

struct StationsView: View {
    @EnvironmentObject private var st: Store
    @StateObject private var loc = LocationHelper()

    @State private var showFavorites = false
    @State private var sortByPrice = true
    @State private var radiusKm = 10
    @State private var searchExpanded = false
    @State private var searchQuery = ""
    @State private var placeLabel = ""
    @State private var coords: (Double, Double)? = nil
    @State private var nearby: [FuelStation] = []
    @State private var updatedAt: Int64 = 0
    @State private var loading = false
    @State private var errorMsg = ""
    @State private var selectedStation: FuelStation? = nil

    private var car: Car? { st.selectedCar }
    private var activeProvider: String { st.fuelApiProvider }
    private var isChargingMode: Bool { activeProvider == PROVIDER_OPENCHARGEMAP }
    private var preferredKey: String? { isChargingMode ? nil : car.flatMap(carFuelKey) }
    private var favorites: [FuelStation] { st.favoriteStationsFor(activeProvider) }

    private var displayedList: [FuelStation] {
        if showFavorites { return favorites }
        let matching = nearby.filter { $0.provider == activeProvider }
        if isChargingMode && sortByPrice {
            return matching.sorted {
                if $0.isOpen != $1.isOpen { return $0.isOpen }
                let p0 = $0.maxPowerKw ?? -1
                let p1 = $1.maxPowerKw ?? -1
                if p0 != p1 { return p0 > p1 }
                return ($0.distKm ?? .infinity) < ($1.distKm ?? .infinity)
            }
        }
        if sortByPrice, let key = preferredKey {
            return matching.sorted {
                if $0.isOpen != $1.isOpen { return $0.isOpen }
                let p0 = $0.priceFor(key) ?? .infinity
                let p1 = $1.priceFor(key) ?? .infinity
                if p0 != p1 { return p0 < p1 }
                return ($0.distKm ?? .infinity) < ($1.distKm ?? .infinity)
            }
        }
        return matching.sorted { ($0.distKm ?? .infinity) < ($1.distKm ?? .infinity) }
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    Picker("Ansicht", selection: $showFavorites) {
                        Text("Umgebung").tag(false)
                        Text("Favoriten (\(favorites.count))").tag(true)
                    }
                    .pickerStyle(.segmented)

                    if !showFavorites {
                        Button {
                            searchExpanded.toggle()
                        } label: {
                            Image(systemName: "magnifyingglass")
                        }
                        .buttonStyle(.bordered)
                    }
                }

                if !showFavorites && searchExpanded {
                    HStack {
                        TextField("PLZ oder Ort", text: $searchQuery)
                            .textFieldStyle(.roundedBorder)
                        Button("Suchen") {
                            Task {
                                guard !searchQuery.trimmingCharacters(in: .whitespaces).isEmpty else { return }
                                loading = true
                                errorMsg = ""
                                if let res = await geocodePlace(searchQuery) {
                                    placeLabel = searchQuery.trimmingCharacters(in: .whitespaces)
                                    coords = res
                                    searchExpanded = false
                                    await loadNearby(lat: res.0, lng: res.1, bypassCache: true)
                                } else {
                                    errorMsg = "Ort nicht gefunden"
                                    loading = false
                                }
                            }
                        }
                        .buttonStyle(.borderedProminent)
                    }
                }

                if !showFavorites {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            filterChipButton(isChargingMode ? "Leistung" : "Preis", selected: sortByPrice) {
                                sortByPrice = true
                            }
                            filterChipButton("Entfernung", selected: !sortByPrice) {
                                sortByPrice = false
                            }
                            ForEach([2, 5, 10, 15, 25], id: \.self) { r in
                                filterChipButton("\(r) km", selected: radiusKm == r) {
                                    radiusKm = r
                                    if let c = coords {
                                        Task { await loadNearby(lat: c.0, lng: c.1) }
                                    }
                                }
                            }
                        }
                    }
                    if !placeLabel.isEmpty {
                        Text("Suche bei: \(placeLabel)")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }

                if updatedAt > 0 {
                    Text("Stand: \(formatDateTimeShort(updatedAt))")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }

                if loading {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                }

                if !errorMsg.isEmpty {
                    Text(errorMsg)
                        .font(.subheadline)
                        .foregroundColor(.red)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.red.opacity(0.12))
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                }

                if !loading && displayedList.isEmpty && errorMsg.isEmpty {
                    Text(showFavorites
                         ? "Noch keine Favoriten gespeichert."
                         : (coords == nil ? "Warte auf Standort oder suche oben nach einer PLZ." : "Keine Stationen im Umkreis gefunden."))
                        .foregroundColor(.secondary)
                        .padding(.vertical, 24)
                }

                ForEach(displayedList) { station in
                    StationCardView(
                        station: station,
                        car: car,
                        isFavorite: st.isFavorite(station.id),
                        onToggleFavorite: {
                            Haptics.play(1)
                            st.toggleFavorite(station)
                        },
                        onClick: {
                            selectedStation = station
                        }
                    )
                }

                Text(isChargingMode ? "Daten: OpenChargeMap (openchargemap.org)" : "Daten: Tankerkönig / MTS-K")
                    .font(.caption2)
                    .foregroundColor(.secondary)
                    .padding(.top, 8)
            }
            .padding(16)
        }
        .refreshable {
            if showFavorites {
                await loadFavorites()
            } else if let c = coords {
                await loadNearby(lat: c.0, lng: c.1)
            } else {
                loc.request()
            }
        }
        .onAppear {
            radiusKm = st.fuelSearchRadius
            loc.request()
        }
        .onChange(of: loc.lastCoordinate?.latitude) { _, _ in
            if coords == nil, let c = loc.lastCoordinate {
                coords = (c.latitude, c.longitude)
                Task { await loadNearby(lat: c.latitude, lng: c.longitude) }
            }
        }
        .onChange(of: activeProvider) { _, _ in
            nearby = []
            if let c = coords {
                Task { await loadNearby(lat: c.0, lng: c.1) }
            }
        }
        .sheet(item: $selectedStation) { station in
            StationDetailSheetView(station: station, car: car)
        }
    }

    private func filterChipButton(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Group {
            if selected {
                Button(title, action: action)
                    .buttonStyle(.borderedProminent)
            } else {
                Button(title, action: action)
                    .buttonStyle(.bordered)
            }
        }
    }

    private func loadNearby(lat: Double, lng: Double, bypassCache: Bool = false) async {
        loading = true
        errorMsg = ""
        do {
            let res = try await st.fetchNearbyStations(lat: lat, lng: lng, radiusKm: radiusKm, bypassCache: bypassCache, provider: activeProvider)
            nearby = res.data
            updatedAt = res.updatedAt
        } catch {
            errorMsg = error.localizedDescription
        }
        loading = false
    }

    private func loadFavorites() async {
        guard !favorites.isEmpty else { return }
        loading = true
        errorMsg = ""
        do {
            let res = try await st.refreshFavoritesPrices(provider: activeProvider)
            updatedAt = res.updatedAt
        } catch {
            errorMsg = error.localizedDescription
        }
        loading = false
    }
}

private struct StationCardView: View {
    let station: FuelStation
    let car: Car?
    let isFavorite: Bool
    let onToggleFavorite: () -> Void
    let onClick: () -> Void

    var body: some View {
        let preferredKey = car.flatMap(carFuelKey)
        Button(action: onClick) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            Circle()
                                .fill(station.isOpen ? Color.green : Color.red)
                                .frame(width: 8, height: 8)
                            Text(station.displayName())
                                .font(.headline)
                                .foregroundColor(.primary)
                                .lineLimit(1)
                        }
                        let distStr = station.distKm.map { "\(f($0, 1)) km · " } ?? ""
                        let statusStr = station.isChargingStation
                            ? (station.statusText.isEmpty ? (station.isOpen ? "Betriebsbereit" : "Status unbekannt") : station.statusText)
                            : (station.isOpen ? "Geöffnet" : "Geschlossen")
                        Text(distStr + statusStr)
                            .font(.caption)
                            .foregroundColor(.secondary)
                        let addr = station.address()
                        if !addr.isEmpty {
                            Text(addr)
                                .font(.caption)
                                .foregroundColor(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer()
                    Button(action: onToggleFavorite) {
                        Image(systemName: isFavorite ? "star.fill" : "star")
                            .foregroundColor(isFavorite ? CarfooColors.orange : .secondary)
                    }
                    .buttonStyle(.borderless)
                }

                if station.isChargingStation {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(station.usageCost.isEmpty ? "Preis nicht angegeben" : station.usageCost)
                                .font(.subheadline.bold())
                            if let pts = station.numPoints {
                                Text(pts == 1 ? "1 Ladepunkt" : "\(pts) Ladepunkte")
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                        }
                        Spacer()
                        if let kw = station.maxPowerKw {
                            let dec = kw.truncatingRemainder(dividingBy: 1.0) == 0 ? 0 : 1
                            Text("\(f(kw, dec)) kW")
                                .font(.title2.bold())
                        }
                    }
                    .padding(10)
                    .background(Color.accentColor.opacity(0.14))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                } else {
                    if let key = preferredKey, let car {
                        HStack {
                            Text(car.fuel).font(.subheadline.bold())
                            Spacer()
                            Text(formatFuelPrice(station.priceFor(key))).font(.title2.bold())
                        }
                        .padding(10)
                        .background(Color.accentColor.opacity(0.14))
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    HStack(spacing: 8) {
                        ForEach(["e5", "e10", "diesel"].filter { $0 != preferredKey }, id: \.self) { k in
                            VStack(spacing: 2) {
                                Text(fuelKeyShort(k)).font(.caption2).foregroundColor(.secondary)
                                Text(formatFuelPrice(station.priceFor(k))).font(.subheadline.bold())
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                    }
                }
            }
            .padding(14)
            .background(Color(.secondarySystemBackground))
            .clipShape(RoundedRectangle(cornerRadius: 18))
        }
        .buttonStyle(.plain)
    }
}

private struct StationDetailSheetView: View {
    @EnvironmentObject private var st: Store
    @Environment(\.dismiss) private var dismiss
    let station: FuelStation
    let car: Car?

    @State private var current: FuelStation
    @State private var chartFuelKey: String

    init(station: FuelStation, car: Car?) {
        self.station = station
        self.car = car
        _current = State(initialValue: station)
        _chartFuelKey = State(initialValue: car.flatMap(carFuelKey) ?? "e5")
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(current.address()).font(.subheadline).foregroundColor(.secondary)

                    HStack(spacing: 10) {
                        Button {
                            st.toggleFavorite(current)
                            Haptics.play(1)
                        } label: {
                            Label(st.isFavorite(current.id) ? "Favorit" : "Merken", systemImage: st.isFavorite(current.id) ? "star.fill" : "star")
                        }
                        .buttonStyle(.bordered)

                        Button {
                            let coord = CLLocationCoordinate2D(latitude: current.lat, longitude: current.lng)
                            let item = MKMapItem(placemark: MKPlacemark(coordinate: coord))
                            item.name = current.displayName()
                            item.openInMaps()
                        } label: {
                            Label("In Karten öffnen", systemImage: "map.fill")
                        }
                        .buttonStyle(.borderedProminent)
                    }

                    if current.isChargingStation {
                        if !current.connectionsSummary.isEmpty {
                            Text("Anschlüsse: \(current.connectionsSummary)").font(.subheadline)
                        }
                        if !current.usageCost.isEmpty {
                            Text("Kosten: \(current.usageCost)").font(.subheadline)
                        }
                        if !current.accessComments.isEmpty {
                            Text("Hinweis: \(current.accessComments)").font(.caption).foregroundColor(.secondary)
                        }
                    } else {
                        Picker("Kraftstoff", selection: $chartFuelKey) {
                            Text("E5").tag("e5")
                            Text("E10").tag("e10")
                            Text("Diesel").tag("diesel")
                        }
                        .pickerStyle(.segmented)

                        let history = st.historyFor(current.id)
                        let pts = history.compactMap { snap in snap.priceFor(chartFuelKey).map { (snap.ts, $0) } }
                        LineChartView(pts: pts, unit: "€/L", formatX: { formatDateTimeShort($0) })

                        if !current.openingTimes.isEmpty {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("Öffnungszeiten").font(.headline)
                                ForEach(current.openingTimes, id: \.self) { line in
                                    Text(line).font(.caption).foregroundColor(.secondary)
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .navigationTitle(current.displayName())
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Fertig") { dismiss() }
                }
            }
            .task {
                if let res = try? await st.fetchStationDetail(station) {
                    current = res.data
                }
            }
        }
    }
}
