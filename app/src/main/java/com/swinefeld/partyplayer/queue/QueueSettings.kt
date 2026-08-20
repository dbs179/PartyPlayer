package com.swinefeld.partyplayer.queue

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists playlist pool, Never-Ending, Music Mix (genres/moods), and Discover.
 * Shared between the UI and the background service.
 */
class QueueSettings(context: Context) {

    private val prefs = context.getSharedPreferences("queue_settings", Context.MODE_PRIVATE)
    private val securePrefs = run {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            "partyplayer_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val _selectedPlaylistIds = MutableStateFlow(loadInitialSelection())
    val selectedPlaylistIds: StateFlow<Set<String>> = _selectedPlaylistIds.asStateFlow()

    private fun loadInitialSelection(): Set<String> {
        if (!prefs.getBoolean(KEY_INITIALIZED, false)) {
            prefs.edit()
                .putStringSet(KEY_SELECTED, DEFAULT_PLAYLIST_IDS)
                .putBoolean(KEY_INITIALIZED, true)
                .apply()
            return DEFAULT_PLAYLIST_IDS
        }
        return prefs.getStringSet(KEY_SELECTED, emptySet())?.toSet() ?: emptySet()
    }

    private val _neverEndingEnabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val neverEndingEnabled: StateFlow<Boolean> = _neverEndingEnabled.asStateFlow()

    /**
     * Refill when upcoming queue size is below this (0 upcoming = on the last song).
     * Never-Ending always adds [setSize] tracks per refill.
     */
    var threshold: Int
        get() = prefs.getInt(KEY_THRESHOLD, DEFAULT_THRESHOLD)
        set(value) = prefs.edit().putInt(KEY_THRESHOLD, value.coerceAtLeast(1)).apply()

    /** Songs to add per Never-Ending set (one DJ announce per set). */
    var setSize: Int
        get() = prefs.getInt(KEY_SET_SIZE, DEFAULT_SET_SIZE)
        set(value) = prefs.edit().putInt(KEY_SET_SIZE, value.coerceIn(1, 25)).apply()

    /** Private one-track playlist used as Spotify playback context. */
    var contextPlaylistId: String
        get() = prefs.getString(KEY_CONTEXT_PLAYLIST_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CONTEXT_PLAYLIST_ID, value).apply()

    var contextPlaylistUri: String
        get() = prefs.getString(KEY_CONTEXT_PLAYLIST_URI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CONTEXT_PLAYLIST_URI, value).apply()

    var contextSilenceUri: String
        get() = prefs.getString(KEY_CONTEXT_SILENCE_URI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CONTEXT_SILENCE_URI, value).apply()

    fun removeFromSelected(id: String) {
        if (id.isBlank() || id !in _selectedPlaylistIds.value) return
        setSelected(_selectedPlaylistIds.value - id)
    }

    @Deprecated("Use setSize", ReplaceWith("setSize"))
    var target: Int
        get() = setSize
        set(value) { setSize = value }

    /** One-time migration from the old threshold=10 / target=25 refill behavior. */
    fun migrateNeverEndingSetDefaults() {
        if (prefs.getBoolean(KEY_NE_SET_V2, false)) return
        prefs.edit()
            .putInt(KEY_THRESHOLD, DEFAULT_THRESHOLD)
            .putInt(KEY_SET_SIZE, DEFAULT_SET_SIZE)
            .remove(KEY_TARGET)
            .putBoolean(KEY_NE_SET_V2, true)
            .apply()
    }

    // ---- Last.fm / Music Mix ----

    private val _lastFmApiKey = MutableStateFlow(prefs.getString(KEY_LASTFM, "") ?: "")
    val lastFmApiKey: StateFlow<String> = _lastFmApiKey.asStateFlow()

    fun lastFmKey(): String = _lastFmApiKey.value.trim()

    fun setLastFmApiKey(key: String) {
        val cleaned = key.trim().take(128)
        _lastFmApiKey.value = cleaned
        prefs.edit().putString(KEY_LASTFM, cleaned).apply()
    }

    fun clearLastFmApiKey() = setLastFmApiKey("")

    /**
     * Enabled genre bucket ids. `null` means "all genres" (same as every bucket on).
     * Stored as a CSV string; missing key → null (all).
     */
    private val _enabledGenres = MutableStateFlow(loadGenres())
    val enabledGenres: StateFlow<Set<String>?> = _enabledGenres.asStateFlow()

    private fun loadGenres(): Set<String>? {
        if (!prefs.contains(KEY_GENRES)) return null
        val raw = prefs.getString(KEY_GENRES, null) ?: return null
        if (raw.isBlank()) return emptySet()
        return raw.split(',').map { it.trim() }.filter { it in GenreBuckets.ALL_IDS }.toSet()
    }

    fun setEnabledGenres(genres: Set<String>?) {
        if (genres == null || genres.containsAll(GenreBuckets.ALL_IDS)) {
            _enabledGenres.value = null
            prefs.edit().remove(KEY_GENRES).apply()
            return
        }
        _enabledGenres.value = genres
        prefs.edit().putString(KEY_GENRES, genres.joinToString(",")).apply()
    }

    fun applyMoodPreset(name: String) {
        val ids = GenreBuckets.MOOD_PRESETS[name]
        setEnabledGenres(ids)
    }

    fun toggleGenre(id: String) {
        if (id !in GenreBuckets.ALL_IDS) return
        val current = _enabledGenres.value ?: GenreBuckets.ALL_IDS.toSet()
        val next = current.toMutableSet()
        if (!next.add(id)) next.remove(id)
        setEnabledGenres(next)
    }

    private val _discoverEnabled = MutableStateFlow(prefs.getBoolean(KEY_DISCOVER, true))
    val discoverEnabled: StateFlow<Boolean> = _discoverEnabled.asStateFlow()

    fun setDiscoverEnabled(enabled: Boolean) {
        _discoverEnabled.value = enabled
        prefs.edit().putBoolean(KEY_DISCOVER, enabled).apply()
    }

    private val _similarCount = MutableStateFlow(
        prefs.getInt(KEY_SIMILAR_COUNT, DEFAULT_SIMILAR_COUNT).coerceIn(0, 50),
    )
    val similarCount: StateFlow<Int> = _similarCount.asStateFlow()

    fun setSimilarCount(count: Int) {
        val n = count.coerceIn(0, 50)
        _similarCount.value = n
        prefs.edit().putInt(KEY_SIMILAR_COUNT, n).apply()
    }

    /** Effective discovery slots for a batch (0 when off or no Last.fm key). */
    fun effectiveSimilarCount(): Int {
        if (!_discoverEnabled.value) return 0
        if (lastFmKey().isBlank()) return 0
        return _similarCount.value
    }

    // ---- Randomness (PartyQueue defaults) ----

    private val _songMemory = MutableStateFlow(
        prefs.getInt(KEY_SONG_MEMORY, DEFAULT_SONG_MEMORY).coerceIn(1, 10_000),
    )
    val songMemory: StateFlow<Int> = _songMemory.asStateFlow()

    fun setSongMemory(value: Int) {
        val n = value.coerceIn(1, 10_000)
        _songMemory.value = n
        prefs.edit().putInt(KEY_SONG_MEMORY, n).apply()
    }

    private val _artistWindow = MutableStateFlow(
        prefs.getInt(KEY_ARTIST_WINDOW, DEFAULT_ARTIST_WINDOW).coerceIn(1, 1000),
    )
    val artistWindow: StateFlow<Int> = _artistWindow.asStateFlow()

    fun setArtistWindow(value: Int) {
        val n = value.coerceIn(1, 1000)
        _artistWindow.value = n
        prefs.edit().putInt(KEY_ARTIST_WINDOW, n).apply()
    }

    private val _artistCap = MutableStateFlow(
        prefs.getInt(KEY_ARTIST_CAP, DEFAULT_ARTIST_CAP).coerceIn(1, 100),
    )
    val artistCap: StateFlow<Int> = _artistCap.asStateFlow()

    fun setArtistCap(value: Int) {
        val n = value.coerceIn(1, 100)
        _artistCap.value = n
        prefs.edit().putInt(KEY_ARTIST_CAP, n).apply()
    }

    private val _strictFill = MutableStateFlow(prefs.getBoolean(KEY_STRICT_FILL, true))
    val strictFill: StateFlow<Boolean> = _strictFill.asStateFlow()

    fun setStrictFill(enabled: Boolean) {
        _strictFill.value = enabled
        prefs.edit().putBoolean(KEY_STRICT_FILL, enabled).apply()
    }

    private val _genreLane = MutableStateFlow(
        prefs.getString(KEY_GENRE_LANE, null)?.takeIf { it.isNotBlank() },
    )
    val genreLaneFlow: StateFlow<String?> = _genreLane.asStateFlow()

    var genreLane: String?
        get() = _genreLane.value
        set(value) {
            val cleaned = value?.takeIf { it.isNotBlank() }
            _genreLane.value = cleaned
            prefs.edit().putString(KEY_GENRE_LANE, cleaned).apply()
        }

    var genreLaneHistory: List<String>
        get() = prefs.getString(KEY_GENRE_LANE_HISTORY, "")
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        set(value) = prefs.edit()
            .putString(KEY_GENRE_LANE_HISTORY, value.take(3).joinToString(","))
            .apply()

    fun recordGenreLane(lane: String) {
        if (lane.isBlank()) return
        val recent = (listOf(lane) + genreLaneHistory.filter { it != lane }).take(3)
        genreLane = lane
        genreLaneHistory = recent
    }

    // ---- DJ announce (Home Assistant TTS) ----

    private val _djAnnounceEnabled = MutableStateFlow(prefs.getBoolean(KEY_DJ_ENABLED, false))
    val djAnnounceEnabled: StateFlow<Boolean> = _djAnnounceEnabled.asStateFlow()

    fun setDjAnnounceEnabled(enabled: Boolean) {
        _djAnnounceEnabled.value = enabled
        prefs.edit().putBoolean(KEY_DJ_ENABLED, enabled).apply()
    }

    private val _haUrl = MutableStateFlow(prefs.getString(KEY_HA_URL, "") ?: "")
    val haUrl: StateFlow<String> = _haUrl.asStateFlow()

    fun setHaUrl(url: String) {
        val cleaned = url.trim().trimEnd('/').take(300)
        _haUrl.value = cleaned
        prefs.edit().putString(KEY_HA_URL, cleaned).apply()
    }

    fun haUrlValue(): String = _haUrl.value.trim().trimEnd('/')

    private val _haToken = MutableStateFlow(securePrefs.getString(KEY_HA_TOKEN, "") ?: "")
    val haToken: StateFlow<String> = _haToken.asStateFlow()

    fun setHaToken(token: String) {
        val cleaned = token.trim().take(500)
        _haToken.value = cleaned
        securePrefs.edit().putString(KEY_HA_TOKEN, cleaned).apply()
    }

    fun clearHaToken() = setHaToken("")

    fun haTokenValue(): String = _haToken.value.trim()

    fun haTokenSet(): Boolean = haTokenValue().isNotBlank()

    fun isHaConfigured(): Boolean = haUrlValue().isNotBlank() && haTokenValue().isNotBlank()

    private val _djTtsProvider = MutableStateFlow(
        prefs.getString(KEY_DJ_PROVIDER, DEFAULT_DJ_PROVIDER) ?: DEFAULT_DJ_PROVIDER,
    )
    val djTtsProvider: StateFlow<String> = _djTtsProvider.asStateFlow()

    fun setDjTtsProvider(provider: String) {
        val id = when (provider.trim().lowercase()) {
            "openai_ha" -> "openai_ha"
            else -> "elevenlabs_ha"
        }
        _djTtsProvider.value = id
        prefs.edit().putString(KEY_DJ_PROVIDER, id).apply()
    }

    private val _djTtsVoice = MutableStateFlow(
        prefs.getString(KEY_DJ_VOICE, DEFAULT_DJ_VOICE) ?: DEFAULT_DJ_VOICE,
    )
    val djTtsVoice: StateFlow<String> = _djTtsVoice.asStateFlow()

    fun setDjTtsVoice(voice: String) {
        val cleaned = voice.trim().take(80)
        _djTtsVoice.value = cleaned
        prefs.edit().putString(KEY_DJ_VOICE, cleaned).apply()
    }

    /**
     * When HA / network is unavailable, speak set announcements with on-device
     * Android TTS (works in airplane mode if the language pack is installed).
     */
    private val _djOfflineAndroidTts = MutableStateFlow(
        prefs.getBoolean(KEY_DJ_OFFLINE_ANDROID, true),
    )
    val djOfflineAndroidTts: StateFlow<Boolean> = _djOfflineAndroidTts.asStateFlow()

    fun setDjOfflineAndroidTts(enabled: Boolean) {
        _djOfflineAndroidTts.value = enabled
        prefs.edit().putBoolean(KEY_DJ_OFFLINE_ANDROID, enabled).apply()
    }

    private val _djName = MutableStateFlow(prefs.getString(KEY_DJ_NAME, DEFAULT_DJ_NAME) ?: DEFAULT_DJ_NAME)
    val djName: StateFlow<String> = _djName.asStateFlow()

    fun setDjName(name: String) {
        val cleaned = name.trim().take(40).ifBlank { DEFAULT_DJ_NAME }
        _djName.value = cleaned
        prefs.edit().putString(KEY_DJ_NAME, cleaned).apply()
    }

    private val _djCatchphrase = MutableStateFlow(prefs.getString(KEY_DJ_CATCHPHRASE, "") ?: "")
    val djCatchphrase: StateFlow<String> = _djCatchphrase.asStateFlow()

    fun setDjCatchphrase(value: String) {
        val cleaned = value.trim().take(80)
        _djCatchphrase.value = cleaned
        prefs.edit().putString(KEY_DJ_CATCHPHRASE, cleaned).apply()
    }

    private val _djAnnounceMaxWords = MutableStateFlow(
        prefs.getInt(KEY_DJ_MAX_WORDS, DEFAULT_DJ_MAX_WORDS).coerceIn(20, 120),
    )
    val djAnnounceMaxWords: StateFlow<Int> = _djAnnounceMaxWords.asStateFlow()

    fun setDjAnnounceMaxWords(value: Int) {
        val n = value.coerceIn(20, 120)
        _djAnnounceMaxWords.value = n
        prefs.edit().putInt(KEY_DJ_MAX_WORDS, n).apply()
    }

    /** One banned phrase per line (case-insensitive match against the spoken script). */
    private val _djBanList = MutableStateFlow(prefs.getString(KEY_DJ_BAN, "") ?: "")
    val djBanList: StateFlow<String> = _djBanList.asStateFlow()

    fun setDjBanList(value: String) {
        val cleaned = value.replace("\r\n", "\n").take(4_000)
        _djBanList.value = cleaned
        prefs.edit().putString(KEY_DJ_BAN, cleaned).apply()
    }

    /** Lines of `Written = Spoken` for TTS-friendly names. */
    private val _djPronunciations = MutableStateFlow(prefs.getString(KEY_DJ_PRONOUNCE, "") ?: "")
    val djPronunciations: StateFlow<String> = _djPronunciations.asStateFlow()

    fun setDjPronunciations(value: String) {
        val cleaned = value.replace("\r\n", "\n").take(4_000)
        _djPronunciations.value = cleaned
        prefs.edit().putString(KEY_DJ_PRONOUNCE, cleaned).apply()
    }

    // ---- Decade / rotation / content ----

    private val _decade = MutableStateFlow(
        prefs.getString(KEY_DECADE, null)?.takeIf { it in DecadePacks.ALL_IDS },
    )
    val decade: StateFlow<String?> = _decade.asStateFlow()

    fun setDecade(id: String?) {
        val cleaned = id?.takeIf { it in DecadePacks.ALL_IDS }
        _decade.value = cleaned
        if (cleaned == null) prefs.edit().remove(KEY_DECADE).apply()
        else prefs.edit().putString(KEY_DECADE, cleaned).apply()
    }

    fun toggleDecade(id: String) {
        setDecade(if (_decade.value == id) null else id)
    }

    private val _randomMoodEnabled = MutableStateFlow(prefs.getBoolean(KEY_RANDOM_MOOD, false))
    val randomMoodEnabled: StateFlow<Boolean> = _randomMoodEnabled.asStateFlow()

    fun setRandomMoodEnabled(enabled: Boolean) {
        if (_kidsLock.value && enabled) return
        _randomMoodEnabled.value = enabled
        prefs.edit().putBoolean(KEY_RANDOM_MOOD, enabled).apply()
    }

    private val _randomDecadeEnabled = MutableStateFlow(prefs.getBoolean(KEY_RANDOM_DECADE, false))
    val randomDecadeEnabled: StateFlow<Boolean> = _randomDecadeEnabled.asStateFlow()

    fun setRandomDecadeEnabled(enabled: Boolean) {
        if (_kidsLock.value && enabled) return
        _randomDecadeEnabled.value = enabled
        prefs.edit().putBoolean(KEY_RANDOM_DECADE, enabled).apply()
    }

    var randomMoodEverySets: Int
        get() = prefs.getInt(KEY_MOOD_EVERY, 1).coerceIn(1, 20)
        set(value) = prefs.edit().putInt(KEY_MOOD_EVERY, value.coerceIn(1, 20)).apply()

    var randomDecadeEverySets: Int
        get() = prefs.getInt(KEY_DECADE_EVERY, 1).coerceIn(1, 20)
        set(value) = prefs.edit().putInt(KEY_DECADE_EVERY, value.coerceIn(1, 20)).apply()

    var randomMoodPool: List<String>
        get() = loadIdList(KEY_MOOD_POOL, DEFAULT_MOOD_POOL)
        set(value) = prefs.edit().putString(KEY_MOOD_POOL, value.joinToString(",")).apply()

    var randomDecadePool: List<String>
        get() = loadIdList(KEY_DECADE_POOL, DecadePacks.ALL.map { it.id })
        set(value) = prefs.edit().putString(KEY_DECADE_POOL, value.joinToString(",")).apply()

    private fun loadIdList(key: String, fallback: List<String>): List<String> {
        if (!prefs.contains(key)) return fallback
        val raw = prefs.getString(key, "") ?: return fallback
        return raw.split(',').map { it.trim() }.filter { it.isNotBlank() }
    }

    private val _filterExplicit = MutableStateFlow(prefs.getBoolean(KEY_FILTER_EXPLICIT, false))
    val filterExplicit: StateFlow<Boolean> = _filterExplicit.asStateFlow()

    fun setFilterExplicit(enabled: Boolean) {
        _filterExplicit.value = enabled
        prefs.edit().putBoolean(KEY_FILTER_EXPLICIT, enabled).apply()
    }

    /** Booth: automatic same-artist Random / Never-Ending showcase sets. */
    private val _sameArtistBatchEnabled =
        MutableStateFlow(prefs.getBoolean(KEY_SAME_ARTIST, DEFAULT_SAME_ARTIST_ENABLED))
    val sameArtistBatchEnabled: StateFlow<Boolean> = _sameArtistBatchEnabled.asStateFlow()

    fun setSameArtistBatchEnabled(enabled: Boolean) {
        if (_kidsLock.value && enabled) return
        _sameArtistBatchEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SAME_ARTIST, enabled).apply()
    }

    private val _sameArtistBatchEveryN = MutableStateFlow(
        prefs.getInt(KEY_SAME_ARTIST_EVERY, DEFAULT_SAME_ARTIST_EVERY).coerceIn(1, 100),
    )
    val sameArtistBatchEveryN: StateFlow<Int> = _sameArtistBatchEveryN.asStateFlow()

    fun setSameArtistBatchEveryN(value: Int) {
        val n = value.coerceIn(1, 100)
        _sameArtistBatchEveryN.value = n
        prefs.edit().putInt(KEY_SAME_ARTIST_EVERY, n).apply()
    }

    private val _kidsLock = MutableStateFlow(prefs.getBoolean(KEY_KIDS_LOCK, false))
    val kidsLock: StateFlow<Boolean> = _kidsLock.asStateFlow()

    fun setKidsLock(enabled: Boolean) {
        if (enabled == _kidsLock.value) return
        if (enabled) {
            persistKidsSnapshot()
            applyMoodPreset("kids")
            setFilterExplicit(true)
            setRandomMoodEnabled(false)
            setRandomDecadeEnabled(false)
            setSameArtistBatchEnabled(false)
        } else {
            restoreKidsSnapshot()
        }
        _kidsLock.value = enabled
        prefs.edit().putBoolean(KEY_KIDS_LOCK, enabled).apply()
    }

    private fun persistKidsSnapshot() {
        val snap = KidsLockSnapshot(
            genres = prefs.getString(KEY_GENRES, null),
            decade = _decade.value,
            randomMood = _randomMoodEnabled.value,
            randomDecade = _randomDecadeEnabled.value,
            filterExplicit = _filterExplicit.value,
            discover = _discoverEnabled.value,
            sameArtist = _sameArtistBatchEnabled.value,
        )
        prefs.edit().putString(KEY_KIDS_SNAP, json.encodeToString(snap)).apply()
    }

    private fun restoreKidsSnapshot() {
        val raw = prefs.getString(KEY_KIDS_SNAP, null) ?: return
        val snap = runCatching { json.decodeFromString<KidsLockSnapshot>(raw) }.getOrNull() ?: return
        if (snap.genres == null) setEnabledGenres(null)
        else setEnabledGenres(snap.genres.split(',').map { it.trim() }.filter { it in GenreBuckets.ALL_IDS }.toSet())
        setDecade(snap.decade)
        _randomMoodEnabled.value = snap.randomMood
        prefs.edit().putBoolean(KEY_RANDOM_MOOD, snap.randomMood).apply()
        _randomDecadeEnabled.value = snap.randomDecade
        prefs.edit().putBoolean(KEY_RANDOM_DECADE, snap.randomDecade).apply()
        setFilterExplicit(snap.filterExplicit)
        setDiscoverEnabled(snap.discover)
        _sameArtistBatchEnabled.value = snap.sameArtist
        prefs.edit().putBoolean(KEY_SAME_ARTIST, snap.sameArtist).apply()
        prefs.edit().remove(KEY_KIDS_SNAP).apply()
    }

    fun mixLine(lane: String?): String {
        val mood = GenreBuckets.MOOD_LABELS[GenreBuckets.moodForSelection(_enabledGenres.value)] ?: "Custom"
        val era = DecadePacks.labelFor(_decade.value)
        val laneLabel = com.swinefeld.partyplayer.queue.genres.GenreFlow.labelFor(lane)
        return buildString {
            append(mood)
            if (era != null) append(" · ").append(era)
            if (laneLabel != "—") append(" · ").append(laneLabel)
        }
    }

    fun toggleSelected(id: String) {
        val next = _selectedPlaylistIds.value.toMutableSet()
        if (!next.add(id)) next.remove(id)
        setSelected(next)
    }

    fun setSelected(ids: Set<String>) {
        _selectedPlaylistIds.value = ids
        prefs.edit().putStringSet(KEY_SELECTED, ids).apply()
    }

    /** Re-apply PartyQueue's default checked playlists. */
    fun applyDefaults() = setSelected(DEFAULT_PLAYLIST_IDS)

    fun setNeverEnding(enabled: Boolean) {
        _neverEndingEnabled.value = enabled
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private companion object {
        const val KEY_SELECTED = "selected_playlist_ids"
        const val KEY_INITIALIZED = "selection_initialized"
        const val KEY_ENABLED = "never_ending_enabled"
        const val KEY_THRESHOLD = "never_ending_threshold"
        const val KEY_TARGET = "never_ending_target" // legacy
        const val KEY_SET_SIZE = "never_ending_set_size"
        const val KEY_CONTEXT_PLAYLIST_ID = "context_playlist_id"
        const val KEY_CONTEXT_PLAYLIST_URI = "context_playlist_uri"
        const val KEY_CONTEXT_SILENCE_URI = "context_silence_uri"
        const val KEY_NE_SET_V2 = "never_ending_set_v2"
        const val DEFAULT_THRESHOLD = 1
        const val DEFAULT_SET_SIZE = 5
        const val KEY_LASTFM = "lastfm_api_key"
        const val KEY_GENRES = "enabled_genres"
        const val KEY_DISCOVER = "discover_enabled"
        const val KEY_SIMILAR_COUNT = "similar_count"
        const val DEFAULT_SIMILAR_COUNT = 2
        const val KEY_SONG_MEMORY = "song_memory"
        const val KEY_ARTIST_WINDOW = "artist_window"
        const val KEY_ARTIST_CAP = "artist_cap"
        const val KEY_STRICT_FILL = "strict_fill"
        const val KEY_GENRE_LANE = "genre_lane"
        const val KEY_GENRE_LANE_HISTORY = "genre_lane_history"
        const val KEY_DJ_ENABLED = "dj_announce_enabled"
        const val KEY_HA_URL = "ha_url"
        const val KEY_HA_TOKEN = "ha_token"
        const val KEY_DJ_PROVIDER = "dj_tts_provider"
        const val KEY_DJ_VOICE = "dj_tts_voice"
        const val KEY_DJ_OFFLINE_ANDROID = "dj_offline_android_tts"
        const val KEY_DJ_NAME = "dj_name"
        const val KEY_DJ_CATCHPHRASE = "dj_catchphrase"
        const val KEY_DJ_MAX_WORDS = "dj_announce_max_words"
        const val KEY_DJ_BAN = "dj_ban_list"
        const val KEY_DJ_PRONOUNCE = "dj_pronunciations"
        const val KEY_DECADE = "decade"
        const val KEY_RANDOM_MOOD = "random_mood_enabled"
        const val KEY_RANDOM_DECADE = "random_decade_enabled"
        const val KEY_MOOD_EVERY = "random_mood_every"
        const val KEY_DECADE_EVERY = "random_decade_every"
        const val KEY_MOOD_POOL = "random_mood_pool"
        const val KEY_DECADE_POOL = "random_decade_pool"
        const val KEY_FILTER_EXPLICIT = "filter_explicit"
        const val KEY_SAME_ARTIST = "same_artist_batch_enabled"
        const val KEY_SAME_ARTIST_EVERY = "same_artist_batch_every_n"
        const val KEY_KIDS_LOCK = "kids_lock"
        const val KEY_KIDS_SNAP = "kids_lock_snapshot"
        const val DEFAULT_DJ_PROVIDER = "elevenlabs_ha"
        const val DEFAULT_DJ_VOICE = "onyx"
        const val DEFAULT_DJ_NAME = "Party DJ"
        const val DEFAULT_DJ_MAX_WORDS = 55
        const val DEFAULT_SONG_MEMORY = 500
        const val DEFAULT_ARTIST_WINDOW = 30
        const val DEFAULT_ARTIST_CAP = 1
        const val DEFAULT_SAME_ARTIST_ENABLED = true
        const val DEFAULT_SAME_ARTIST_EVERY = 8
        val DEFAULT_MOOD_POOL = listOf("party", "chill", "country", "heavy", "rap")
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class KidsLockSnapshot(
    val genres: String? = null,
    val decade: String? = null,
    val randomMood: Boolean = false,
    val randomDecade: Boolean = false,
    val filterExplicit: Boolean = false,
    val discover: Boolean = true,
    val sameArtist: Boolean = true,
)
