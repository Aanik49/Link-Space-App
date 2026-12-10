package com.linkspace.app.data.repository

import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.CollectionUse
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.dao.TypeCount
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.ReminderEntry
import com.linkspace.app.domain.revisit.RevisitDates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Counts for the last seven days. All of it comes from the database. */
data class WeeklyRecap(
    val saved: Int,
    val opened: Int,
    val collections: List<CollectionUse>,
    val types: List<TypeCount>,
) {
    val isEmpty get() = saved == 0 && opened == 0
}

data class RevisitData(
    val onThisDay: List<LibraryItem>,
    val forgotten: List<LibraryItem>,
    val forgottenCount: Int,
    val forgottenDays: Int,
    val recentlyOpened: List<LibraryItem>,
    val reminders: List<ReminderEntry>,
    val recap: WeeklyRecap,
    /** What the user is reading, then what they lined up. [upNextCount] counts the whole list, not just the shown part. */
    val upNext: List<LibraryItem> = emptyList(),
    val upNextCount: Int = 0,
)

@Singleton
class RevisitRepository @Inject constructor(
    private val items: SavedItemDao,
    private val collections: CollectionDao,
    private val library: LibraryRepository,
    private val reminders: ReminderRepository,
    private val preferences: UserPreferencesRepository,
) {
    /** Every section is a small, limited query. The library is never read whole. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(now: () -> Long = ::nowMillis, zone: ZoneId = ZoneId.systemDefault()): Flow<RevisitData> =
        preferences.preferences.map { it.forgottenDays }.distinctUntilChanged().flatMapLatest { days ->
            val t = now()
            val since = t - RevisitDates.WEEK_MILLIS
            val cutoff = t - days * RevisitDates.DAY_MILLIS

            val sections = combine(
                library.linked(items.observeOnThisDay(RevisitDates.monthDay(t, zone), RevisitDates.startOfYear(t, zone), SECTION_LIMIT)),
                library.linked(items.observeForgotten(cutoff, SECTION_LIMIT)),
                items.observeForgottenCount(cutoff),
                library.linked(items.observeRecentlyOpened(SECTION_LIMIT)),
                reminders.observePending(),
            ) { onThisDay, forgotten, forgottenCount, opened, pending ->
                RevisitData(onThisDay, forgotten, forgottenCount, days, opened, pending, WeeklyRecap(0, 0, emptyList(), emptyList()))
            }
            val recap = combine(
                items.observeSavedSince(since),
                items.observeOpenedSince(since),
                collections.observeMostUsedSince(since, 3),
                items.observeTypeCountsSince(since),
            ) { saved, opened, top, types -> WeeklyRecap(saved, opened, top, types) }

            val upNext = combine(library.linked(items.observeUpNext(SECTION_LIMIT)), items.observeUpNextCount()) { list, count -> list to count }

            combine(sections, recap, upNext) { s, r, u -> s.copy(recap = r, upNext = u.first, upNextCount = u.second) }
        }

    companion object {
        const val SECTION_LIMIT = 10
    }
}
