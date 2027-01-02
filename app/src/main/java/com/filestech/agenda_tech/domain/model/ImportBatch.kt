package com.filestech.agenda_tech.domain.model

/**
 * The events an import writes, all together or not at all, with what ties a changed occurrence to its
 * series. An occurrence and the date its series no longer produces are one fact, as in
 * `EventRepository.upsertOverrideAtomic`: written apart, one of the two could be missing.
 */
data class ImportBatch(
    val events: List<Event>,
    /**
     * Place in [events] of an occurrence → place of its series, when the series is new too: it has no id to
     * be named by until it is written.
     */
    val newSeriesOf: Map<Int, Int> = emptyMap(),
    /** Id of a series of the agenda that is not in [events] → the dates it must leave out from now on. */
    val excludedDates: Map<Long, List<Long>> = emptyMap(),
)
