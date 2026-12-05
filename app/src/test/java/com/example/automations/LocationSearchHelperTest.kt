package com.example.automations

import com.example.automations.util.LocationSearchHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationSearchHelperTest {

    @Test
    fun parsePhotonJson_withEiffelTowerResponse_parsesCorrectly() {
        val json = """
            {
                "type": "FeatureCollection",
                "features": [
                    {
                        "type": "Feature",
                        "geometry": {
                            "type": "Point",
                            "coordinates": [2.2945006, 48.8582599]
                        },
                        "properties": {
                            "osm_type": "W",
                            "osm_id": 5013364,
                            "name": "Tour Eiffel",
                            "housenumber": "5",
                            "street": "Avenue Anatole France",
                            "locality": "Gros-Caillou",
                            "district": "Paris",
                            "city": "Paris",
                            "state": "Île-de-France",
                            "country": "France",
                            "postcode": "75007"
                        }
                    }
                ]
            }
        """.trimIndent()

        val results = LocationSearchHelper.parsePhotonJson(json)
        assertEquals(1, results.size)

        val item = results[0]
        assertEquals("Tour Eiffel", item.title)
        assertEquals(48.8582599, item.latitude, 0.00001)
        assertEquals(2.2945006, item.longitude, 0.00001)
        assertTrue(item.subtitle.contains("Avenue Anatole France"))
        assertTrue(item.subtitle.contains("Paris"))
        assertTrue(item.subtitle.contains("France"))
    }

    @Test
    fun parsePhotonJson_withStreetOnly_usesStreetAsTitle() {
        val json = """
            {
                "type": "FeatureCollection",
                "features": [
                    {
                        "type": "Feature",
                        "geometry": {
                            "type": "Point",
                            "coordinates": [-0.127758, 51.507351]
                        },
                        "properties": {
                            "housenumber": "10",
                            "street": "Downing Street",
                            "city": "London",
                            "country": "United Kingdom"
                        }
                    }
                ]
            }
        """.trimIndent()

        val results = LocationSearchHelper.parsePhotonJson(json)
        assertEquals(1, results.size)
        val item = results[0]
        assertEquals("10 Downing Street", item.title)
        assertEquals(51.507351, item.latitude, 0.00001)
        assertEquals(-0.127758, item.longitude, 0.00001)
        assertEquals("London, United Kingdom", item.subtitle)
    }

    @Test
    fun parsePhotonJson_withEmptyOrInvalidFeatures_returnsEmptyList() {
        val emptyFeatures = """{"type": "FeatureCollection", "features": []}"""
        assertTrue(LocationSearchHelper.parsePhotonJson(emptyFeatures).isEmpty())

        val malformedJson = """{"invalid": true}"""
        assertTrue(LocationSearchHelper.parsePhotonJson(malformedJson).isEmpty())

        val invalidCoords = """
            {
                "type": "FeatureCollection",
                "features": [
                    {
                        "type": "Feature",
                        "geometry": { "coordinates": [1.0] },
                        "properties": { "name": "Bad" }
                    }
                ]
            }
        """.trimIndent()
        assertTrue(LocationSearchHelper.parsePhotonJson(invalidCoords).isEmpty())
    }
}
