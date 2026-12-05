package com.example.automations.domain.model

/**
 * Represents a geographical search result from geocoding.
 *
 * @property title Primary name of the location or landmark (e.g. "Eiffel Tower", "Central Park").
 * @property subtitle Supplementary address information (e.g. "Paris, France" or "New York, NY, USA").
 * @property latitude WGS84 latitude coordinate.
 * @property longitude WGS84 longitude coordinate.
 */
data class LocationSearchResult(
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double
)
