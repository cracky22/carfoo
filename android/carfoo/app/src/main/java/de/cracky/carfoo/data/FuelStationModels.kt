package de.cracky.carfoo

const val FUEL_CACHE_MS = 5 * 60 * 1000L
const val PROVIDER_TANKERKOENIG = "tankerkoenig"
const val PROVIDER_OPENCHARGEMAP = "openchargemap"

data class FuelFetchResult<T>(
    val data: T,
    val fromCache: Boolean,
    val updatedAt: Long
)

data class FuelProvider(
    val id: String,
    val label: String,
    val keyHint: String,
    val registerUrl: String,
    val supportsList: Boolean = true,
    val isElectric: Boolean = false
)

val FUEL_PROVIDERS = listOf(
    FuelProvider(
        id = PROVIDER_TANKERKOENIG,
        label = "Tankerkönig (DE)",
        keyHint = "API-Key von tankerkoenig.de",
        registerUrl = "https://onboarding.tankerkoenig.de",
        isElectric = false
    ),
    FuelProvider(
        id = PROVIDER_OPENCHARGEMAP,
        label = "OpenChargeMap (Elektro)",
        keyHint = "API-Key von openchargemap.org",
        registerUrl = "https://openchargemap.org/site/profile/applications",
        isElectric = true
    )
)

fun defaultFuelProviderFor(car: Car?): String =
    if (car != null && isElectric(car)) PROVIDER_OPENCHARGEMAP else PROVIDER_TANKERKOENIG

fun fuelProviderById(id: String): FuelProvider =
    FUEL_PROVIDERS.find { it.id == id } ?: FUEL_PROVIDERS.first()

data class FuelStation(
    val id: String,
    val name: String,
    val brand: String,
    val street: String,
    val houseNumber: String,
    val postCode: String,
    val place: String,
    val lat: Double,
    val lng: Double,
    val distKm: Double? = null,
    val isOpen: Boolean = false,
    val e5: Double? = null,
    val e10: Double? = null,
    val diesel: Double? = null,
    val wholeDay: Boolean? = null,
    val openingTimes: List<String> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
    val provider: String = PROVIDER_TANKERKOENIG,
    val usageCost: String = "",
    val maxPowerKw: Double? = null,
    val numPoints: Int? = null,
    val connectionsSummary: String = "",
    val operatorName: String = "",
    val statusText: String = "",
    val accessComments: String = ""
) {
    fun isChargingStation(): Boolean = provider == PROVIDER_OPENCHARGEMAP

    fun displayName(): String = when {
        isChargingStation() -> name.ifBlank { operatorName.ifBlank { "Ladestation" } }
        else -> brand.takeIf { it.isNotBlank() } ?: name.ifBlank { "Tankstelle" }
    }

    fun address(): String {
        val line1 = listOf(street, houseNumber).filter { it.isNotBlank() }.joinToString(" ")
        val line2 = listOf(postCode, place).filter { it.isNotBlank() }.joinToString(" ")
        return listOf(line1, line2).filter { it.isNotBlank() }.joinToString(", ")
    }

    fun priceFor(key: String): Double? = when (key) {
        "e5" -> e5
        "e10" -> e10
        "diesel" -> diesel
        else -> null
    }
}

data class PriceSnapshot(
    val ts: Long,
    val e5: Double?,
    val e10: Double?,
    val diesel: Double?,
    val isOpen: Boolean
) {
    fun priceFor(key: String): Double? = when (key) {
        "e5" -> e5
        "e10" -> e10
        "diesel" -> diesel
        else -> null
    }
}

fun carFuelKey(car: Car): String? = when (car.fuel) {
    "Super E5" -> "e5"
    "Super E10" -> "e10"
    "Diesel" -> "diesel"
    else -> null
}

fun fuelKeyLabel(key: String): String = when (key) {
    "e5" -> "Super E5"
    "e10" -> "Super E10"
    "diesel" -> "Diesel"
    else -> key
}

fun fuelKeyShort(key: String): String = when (key) {
    "e5" -> "E5"
    "e10" -> "E10"
    "diesel" -> "Diesel"
    else -> key
}

fun formatFuelPrice(price: Double?): String = if (price == null || !price.isFinite() || price <= 0.0) "–" else "${f(price, 3)} €"
