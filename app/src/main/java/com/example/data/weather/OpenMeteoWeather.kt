package com.example.data.weather

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@JsonClass(generateAdapter = true)
data class OpenMeteoResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val current: CurrentWeatherDto? = null,
    val hourly: HourlyWeatherDto? = null
)

@JsonClass(generateAdapter = true)
data class CurrentWeatherDto(
    val time: String? = null,
    @Json(name = "temperature_2m") val temperature2m: Double = 0.0,
    @Json(name = "wind_speed_10m") val windSpeed10m: Double = 0.0,
    @Json(name = "weather_code") val weatherCode: Int = 0
)

@JsonClass(generateAdapter = true)
data class HourlyWeatherDto(
    val time: List<String> = emptyList(),
    @Json(name = "temperature_2m") val temperature2m: List<Double> = emptyList(),
    @Json(name = "precipitation_probability") val precipitationProbability: List<Int> = emptyList(),
    @Json(name = "wind_speed_10m") val windSpeed10m: List<Double> = emptyList(),
    @Json(name = "weather_code") val weatherCode: List<Int> = emptyList()
)

interface OpenMeteoApi {
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,wind_speed_10m,weather_code",
        @Query("hourly") hourly: String = "temperature_2m,precipitation_probability,wind_speed_10m,weather_code",
        @Query("forecast_days") forecastDays: Int = 1,
        @Query("timezone") timezone: String = "auto"
    ): OpenMeteoResponse
}

enum class WeatherCondition(val label: String) {
    CLEAR("Clear"),
    PARTLY_CLOUDY("Partly Cloudy"),
    CLOUDY("Overcast"),
    FOG("Fog"),
    DRIZZLE("Drizzle"),
    RAIN("Rain"),
    SNOW("Snow"),
    THUNDERSTORM("Storm");

    companion object {
        fun fromWmoCode(code: Int): WeatherCondition = when (code) {
            0 -> CLEAR
            1, 2 -> PARTLY_CLOUDY
            3 -> CLOUDY
            45, 48 -> FOG
            51, 53, 55, 56, 57 -> DRIZZLE
            61, 63, 65, 66, 67, 80, 81, 82 -> RAIN
            71, 73, 75, 77, 85, 86 -> SNOW
            95, 96, 99 -> THUNDERSTORM
            else -> PARTLY_CLOUDY
        }
    }
}

data class HourlyForecastSlot(
    val hourLabel: String,
    val temperatureC: Double,
    val rainProbabilityPercent: Int,
    val windSpeedKmh: Double,
    val condition: WeatherCondition
)

data class WeatherState(
    val isLoading: Boolean = false,
    val temperatureC: Double? = null,
    val windSpeedKmh: Double? = null,
    val rainProbabilityPercent: Int? = null,
    val condition: WeatherCondition = WeatherCondition.CLEAR,
    val next3Hours: List<HourlyForecastSlot> = emptyList(),
    val lastUpdatedMs: Long = 0L,
    val errorMessage: String? = null
)

class WeatherRepository {

    private val api: OpenMeteoApi by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OpenMeteoApi::class.java)
    }

    private val _weatherState = MutableStateFlow(WeatherState())
    val weatherState: StateFlow<WeatherState> = _weatherState.asStateFlow()

    private var lastLat: Double? = null
    private var lastLon: Double? = null

    suspend fun refreshIfNeeded(latitude: Double, longitude: Double, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val prevLat = lastLat
        val prevLon = lastLon
        val elapsedMs = now - _weatherState.value.lastUpdatedMs
        val movedFar = prevLat == null || prevLon == null ||
            abs(latitude - prevLat) > 0.02 || abs(longitude - prevLon) > 0.02

        if (!force && !movedFar && elapsedMs < TEN_MINUTES_MS && _weatherState.value.temperatureC != null) {
            return
        }

        _weatherState.value = _weatherState.value.copy(isLoading = true, errorMessage = null)
        try {
            val response = api.getForecast(latitude = latitude, longitude = longitude)
            lastLat = latitude
            lastLon = longitude

            val currentDto = response.current
            val hourlyDto = response.hourly
            val currentHourPrefix = currentDto?.time?.take(13) // "yyyy-MM-ddTHH"

            val startIdx = if (hourlyDto != null && currentHourPrefix != null) {
                val found = hourlyDto.time.indexOfFirst { it.startsWith(currentHourPrefix) }
                if (found >= 0) found else 0
            } else {
                0
            }

            val currentRainProb = hourlyDto?.precipitationProbability?.getOrNull(startIdx) ?: 0
            val nextSlots = mutableListOf<HourlyForecastSlot>()
            if (hourlyDto != null) {
                for (offset in 1..3) {
                    val idx = startIdx + offset
                    if (idx < hourlyDto.time.size) {
                        val rawTime = hourlyDto.time[idx]
                        val hourLabel = formatHourLabel(rawTime)
                        nextSlots.add(
                            HourlyForecastSlot(
                                hourLabel = hourLabel,
                                temperatureC = hourlyDto.temperature2m.getOrNull(idx)
                                    ?: currentDto?.temperature2m ?: 0.0,
                                rainProbabilityPercent = hourlyDto.precipitationProbability.getOrNull(idx) ?: 0,
                                windSpeedKmh = hourlyDto.windSpeed10m.getOrNull(idx) ?: 0.0,
                                condition = WeatherCondition.fromWmoCode(
                                    hourlyDto.weatherCode.getOrNull(idx) ?: 0
                                )
                            )
                        )
                    }
                }
            }

            _weatherState.value = WeatherState(
                isLoading = false,
                temperatureC = currentDto?.temperature2m,
                windSpeedKmh = currentDto?.windSpeed10m,
                rainProbabilityPercent = currentRainProb,
                condition = WeatherCondition.fromWmoCode(currentDto?.weatherCode ?: 0),
                next3Hours = nextSlots,
                lastUpdatedMs = now,
                errorMessage = null
            )
        } catch (e: Exception) {
            _weatherState.value = _weatherState.value.copy(
                isLoading = false,
                errorMessage = "Weather unavailable: ${e.localizedMessage ?: "Network error"}"
            )
        }
    }

    private fun formatHourLabel(isoTime: String): String {
        return try {
            val parsed = LocalDateTime.parse(isoTime, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            parsed.format(DateTimeFormatter.ofPattern("HH:00"))
        } catch (_: Exception) {
            isoTime.takeLast(5)
        }
    }

    companion object {
        private const val TEN_MINUTES_MS = 10 * 60 * 1000L
    }
}
