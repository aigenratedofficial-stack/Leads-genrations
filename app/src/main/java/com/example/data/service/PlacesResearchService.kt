package com.example.data.service

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.Lead
import com.example.data.model.LeadResearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

private const val TAG = "PlacesResearchService"
private const val PLACES_SEARCH_TEXT_URL = "https://places.googleapis.com/v1/places:searchText"
private const val PLACES_FIELD_MASK =
    "places.id,places.displayName,places.formattedAddress,places.googleMapsUri," +
        "places.websiteUri,places.internationalPhoneNumber,places.nationalPhoneNumber," +
        "places.rating,places.userRatingCount,places.regularOpeningHours.weekdayDescriptions," +
        "places.editorialSummary,places.primaryTypeDisplayName"

class PlacesResearchService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {

    fun isPlacesApiConfigured(): Boolean {
        val key = BuildConfig.GOOGLE_MAPS_API_KEY.trim()
        return key.isNotBlank() &&
            key != "YOUR_GOOGLE_MAPS_API_KEY" &&
            !key.startsWith("MY_")
    }

    suspend fun researchBusiness(
        lead: Lead,
        analyzeWebsite: Boolean
    ): LeadResearch = withContext(Dispatchers.IO) {
        val sources = mutableListOf<String>()
        var placeId = ""
        var googleMapsUrl = ""
        var verifiedAddress = ""
        var verifiedPhone = ""
        var verifiedWebsite = ""
        var googleRating = -1.0
        var reviewCount = -1L
        var openingHours = ""
        var businessDescription = ""

        if (isPlacesApiConfigured()) {
            val query = listOf(lead.businessName, lead.location, lead.address, lead.category)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()

            try {
                val payload = JSONObject().apply {
                    put("textQuery", query)
                    put("maxResultCount", 1)
                }
                val request = Request.Builder()
                    .url(PLACES_SEARCH_TEXT_URL)
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Content-Type", "application/json")
                    .header("X-Goog-Api-Key", BuildConfig.GOOGLE_MAPS_API_KEY.trim())
                    .header("X-Goog-FieldMask", PLACES_FIELD_MASK)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (response.isSuccessful && bodyStr.isNotBlank()) {
                        val root = JSONObject(bodyStr)
                        val places = root.optJSONArray("places")
                        if (places != null && places.length() > 0) {
                            val place = places.getJSONObject(0)
                            placeId = place.optString("id")
                            googleMapsUrl = place.optString("googleMapsUri")
                            verifiedAddress = place.optString("formattedAddress")
                            verifiedPhone = place.optString("internationalPhoneNumber")
                                .ifBlank { place.optString("nationalPhoneNumber") }
                            verifiedWebsite = place.optString("websiteUri")
                            if (place.has("rating")) {
                                googleRating = place.optDouble("rating", -1.0)
                            }
                            if (place.has("userRatingCount")) {
                                reviewCount = place.optLong("userRatingCount", -1L)
                            }
                            val hoursObj = place.optJSONObject("regularOpeningHours")
                            val weekdayArray = hoursObj?.optJSONArray("weekdayDescriptions")
                            if (weekdayArray != null && weekdayArray.length() > 0) {
                                openingHours = (0 until weekdayArray.length())
                                    .joinToString("\n") { weekdayArray.optString(it) }
                            }
                            val editorial = place.optJSONObject("editorialSummary")?.optString("text").orEmpty()
                            val primaryType = place.optJSONObject("primaryTypeDisplayName")?.optString("text").orEmpty()
                            businessDescription = listOf(primaryType, editorial)
                                .filter { it.isNotBlank() }
                                .joinToString(" — ")
                            sources.add("Google Places API")
                        } else {
                            sources.add("Google Places API (no matching listing found)")
                        }
                    } else {
                        Log.w(TAG, "Places API returned HTTP ${response.code}")
                        sources.add("Google Places API error (HTTP ${response.code})")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Places API call failed", e)
                sources.add("Google Places lookup unavailable (${e.localizedMessage ?: "network error"})")
            }
        } else {
            sources.add("Google Places API key not configured")
        }

        val targetWebsite = verifiedWebsite.ifBlank { lead.website }.trim()
        var websiteSummary = ""
        if (analyzeWebsite && targetWebsite.isNotBlank()) {
            val extracted = fetchSafePublicWebsiteSummary(targetWebsite)
            if (extracted.isNotBlank()) {
                websiteSummary = extracted
                sources.add("Public Website")
            }
        }

        if (sources.isEmpty()) {
            sources.add("Uploaded Lead Data Only")
        }

        LeadResearch(
            source = sources.joinToString(" + ").take(200),
            placeId = placeId.take(200),
            googleMapsUrl = googleMapsUrl.take(500),
            verifiedAddress = verifiedAddress.take(400),
            verifiedPhone = verifiedPhone.take(60),
            verifiedWebsite = verifiedWebsite.take(500),
            googleRating = googleRating,
            reviewCount = reviewCount,
            openingHours = openingHours.take(1000),
            businessDescription = businessDescription.take(1500),
            websiteSummary = websiteSummary.take(2000)
        )
    }

    /**
     * Safely fetches publicly accessible website metadata while blocking private/loopback/link-local hosts.
     */
    private fun fetchSafePublicWebsiteSummary(rawUrl: String): String {
        val normalizedUrl = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl
        } else {
            "https://$rawUrl"
        }

        val uri = try {
            URI(normalizedUrl)
        } catch (_: Exception) {
            return ""
        }

        val scheme = uri.scheme?.lowercase() ?: return ""
        if (scheme != "http" && scheme != "https") return ""
        val host = uri.host?.lowercase() ?: return ""
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return ""

        // Verify DNS resolution points strictly to public routable addresses
        val isPublic = try {
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.all { addr ->
                !addr.isAnyLocalAddress &&
                    !addr.isLoopbackAddress &&
                    !addr.isLinkLocalAddress &&
                    !addr.isSiteLocalAddress &&
                    !addr.isMulticastAddress
            }
        } catch (_: Exception) {
            false
        }
        if (!isPublic) return ""

        return try {
            val request = Request.Builder()
                .url(normalizedUrl)
                .header("User-Agent", "LeadPulseResearchBot/1.0 (+public-metadata)")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return ""
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.isNotBlank() && !contentType.contains("text/html") && !contentType.contains("text/plain")) {
                    return ""
                }
                val bytes = response.body?.byteStream()?.use { stream ->
                    val buffer = ByteArray(65_536)
                    var total = 0
                    while (total < buffer.size) {
                        val read = stream.read(buffer, total, buffer.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    buffer.copyOf(total)
                } ?: return ""

                extractReadableWebsiteSummary(String(bytes, Charsets.UTF_8))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Website fetch skipped for $host: ${e.message}")
            ""
        }
    }

    private fun extractReadableWebsiteSummary(html: String): String {
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.cleanHtml().orEmpty()

        val metaDesc = Regex(
            """<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.cleanHtml().orEmpty()

        val headings = Regex("<h[12][^>]*>(.*?)</h[12]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { it.groupValues[1].cleanHtml() }
            .filter { it.length in 4..120 }
            .distinct()
            .take(5)
            .toList()

        val strippedBody = html
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .cleanHtml()
            .take(700)

        return buildList {
            if (title.isNotBlank()) add("Title: $title")
            if (metaDesc.isNotBlank()) add("Description: $metaDesc")
            if (headings.isNotEmpty()) add("Headings: ${headings.joinToString(" | ")}")
            if (strippedBody.isNotBlank()) add("Snippet: $strippedBody")
        }.joinToString("\n").take(1900)
    }

    private fun String.cleanHtml(): String =
        replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
}
