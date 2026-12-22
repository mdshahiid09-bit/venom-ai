package com.venomai.free.data.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactLocationResolverTest {

    @Test
    fun parseNominatimReverseJsonExtractsRuralVillageCityAndState() {
        val sampleJson = """
            {
              "display_name": "Rampur, Muzaffarpur, Bihar, 842001, India",
              "address": {
                "village": "Rampur",
                "state_district": "Muzaffarpur",
                "state": "Bihar",
                "country": "India"
              }
            }
        """.trimIndent()

        val parsed = ExactLocationResolver.parseNominatimReverseJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("Rampur", parsed!!.village)
        assertEquals("Muzaffarpur", parsed.district)
        assertEquals("Bihar", parsed.state)

        val formatted = ExactLocationResolver.formatShortLocation(
            village = parsed.village,
            locality = parsed.locality,
            city = parsed.city,
            district = parsed.district,
            state = parsed.state,
            country = parsed.country
        )
        assertEquals("Rampur, Muzaffarpur, Bihar", formatted)
    }

    @Test
    fun mergeReverseGeoPrefersNominatimVillageOverGeocoderLocality() {
        val geocoder = ReverseGeoResult(
            village = "Block Road",
            city = "Patna",
            state = "Bihar"
        )
        val nominatim = ReverseGeoResult(
            village = "Danapur Nizamat",
            city = "Patna",
            state = "Bihar"
        )
        val merged = ExactLocationResolver.mergeReverseGeo(geocoder, nominatim)
        assertEquals("Danapur Nizamat", merged.village)
        assertEquals("Patna", merged.city)
        assertEquals("Bihar", merged.state)

        // Null-safety edge cases: both null, geocoder null, nominatim null
        assertEquals(ReverseGeoResult(), ExactLocationResolver.mergeReverseGeo(null, null))
        assertEquals(nominatim, ExactLocationResolver.mergeReverseGeo(null, nominatim))
        assertEquals(geocoder, ExactLocationResolver.mergeReverseGeo(geocoder, null))
    }

    @Test
    fun formatShortLocationDeduplicatesMatchingVillageAndCity() {
        val formatted = ExactLocationResolver.formatShortLocation(
            village = "Patna",
            locality = "",
            city = "patna",
            district = "Patna",
            state = "Bihar"
        )
        assertEquals("Patna, Bihar", formatted)
    }

    @Test
    fun parseNominatimReverseJsonHandlesMalformedInputSafely() {
        assertNull(ExactLocationResolver.parseNominatimReverseJson("not-json"))
        assertNull(ExactLocationResolver.parseNominatimReverseJson(""))
    }

    @Test
    fun unavailableFallbackIsHonestAndNeverLeaksOldCoords() {
        val gpsOff = ExactLocationResolver.buildUnavailableData(
            ExactLocationResolver.STATUS_GPS_OFF,
            "Device GPS/Location is turned off."
        )
        val voice = ExactLocationResolver.buildVoiceToolResponse(gpsOff)
        assertTrue(voice.contains("EXACT_LOCATION_GPS_OFF"))
        assertTrue(voice.contains("Location Settings"))
        assertTrue(voice.contains("Never guess"))
        assertNull(gpsOff.latitude)
        assertNull(gpsOff.longitude)
    }

    @Test
    fun mapsUrlUsesCleanLatLonFormat() {
        val url = ExactLocationResolver.buildMapsUrl(26.120888, 85.364720)
        assertEquals("https://maps.google.com/?q=26.120888,85.364720", url)
    }
}
