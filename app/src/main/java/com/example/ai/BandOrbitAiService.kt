package com.example.ai

import android.util.Log
import com.example.data.Artist
import com.example.data.PlaylistStyle
import com.example.data.ResearchSource
import com.example.data.sanitizeNoEmDash
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "BandOrbitAiService"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val AI_TIMEOUT_MS = 60_000L
private const val SEARCH_COOLDOWN_MS = 60_000L

data class FirstOrderAiResearch(
  val primarySource: String,
  val similarTo: List<String>,
  val influencedBy: List<String>,
  val followers: List<String>,
  val associatedWith: List<String>,
  val memberOf: List<String>,
  val lastFmSimilar: List<String>,
  val lastFmTags: List<String>,
  val sideProjectNotes: List<String>,
  val transparencyNote: String?,
  val sources: List<ResearchSource>,
)

data class SecondOrderAiConnection(
  val viaArtist: String,
  val relationship: String,
  val source: String,
)

data class SecondOrderAiDiscovery(
  val name: String,
  val connections: List<SecondOrderAiConnection>,
)

data class SecondOrderAiResearch(
  val expandedFirstOrderNames: List<String>,
  val discoveries: List<SecondOrderAiDiscovery>,
  val transparencyNote: String?,
  val sources: List<ResearchSource>,
)

data class CuratedTrackIdea(
  val artistName: String,
  val trackTitle: String,
  val albumTitle: String,
  val cutReason: String,
  val orbitOrder: Int,
)

class BandOrbitAiService {

  private val searchGroundingCooldownUntil = AtomicLong(0L)

  // --- Structured Output Schemas (Schema.obj) ---

  private val firstOrderSchema: Schema by lazy {
    Schema.obj(
      properties = mapOf(
        "primarySource" to Schema.string(description = "Primary source used, e.g. AllMusic, Last.fm (Fallback), AllMusic + Last.fm, or AllMusic + Catalog (Grounded)"),
        "allMusic" to Schema.obj(
          properties = mapOf(
            "similarTo" to Schema.array(items = Schema.string()),
            "influencedBy" to Schema.array(items = Schema.string()),
            "followers" to Schema.array(items = Schema.string()),
            "associatedWith" to Schema.array(items = Schema.string()),
            "memberOf" to Schema.array(items = Schema.string()),
          ),
        ),
        "lastFmSimilar" to Schema.array(items = Schema.string()),
        "lastFmTags" to Schema.array(items = Schema.string()),
        "sideProjectNotes" to Schema.array(items = Schema.string()),
        "transparencyNote" to Schema.string(nullable = true),
      ),
      optionalProperties = listOf("transparencyNote"),
    )
  }

  private val secondOrderSchema: Schema by lazy {
    Schema.obj(
      properties = mapOf(
        "expandedFirstOrderNames" to Schema.array(items = Schema.string()),
        "discoveries" to Schema.array(
          items = Schema.obj(
            properties = mapOf(
              "name" to Schema.string(),
              "connections" to Schema.array(
                items = Schema.obj(
                  properties = mapOf(
                    "viaArtist" to Schema.string(),
                    "relationship" to Schema.string(),
                    "source" to Schema.string(),
                  ),
                ),
              ),
            ),
          ),
        ),
        "transparencyNote" to Schema.string(nullable = true),
      ),
      optionalProperties = listOf("transparencyNote"),
    )
  }

  private val playlistSchema: Schema by lazy {
    Schema.obj(
      properties = mapOf(
        "tracks" to Schema.array(
          items = Schema.obj(
            properties = mapOf(
              "artistName" to Schema.string(),
              "trackTitle" to Schema.string(),
              "albumTitle" to Schema.string(),
              "cutReason" to Schema.string(),
              "orbitOrder" to Schema.integer(),
            ),
          ),
        ),
      ),
    )
  }

  // --- Lazily Initialized Models ---

  private val firstOrderSearchModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = MODEL_NAME,
      generationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = firstOrderSchema
      },
      systemInstruction = content { text(FIRST_ORDER_SYSTEM_INSTRUCTION) },
      tools = listOf(Tool.googleSearch()),
    )
  }

  private val firstOrderSearchPlainModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = MODEL_NAME,
      systemInstruction = content { text(FIRST_ORDER_SYSTEM_INSTRUCTION) },
      tools = listOf(Tool.googleSearch()),
    )
  }

  private val firstOrderCatalogModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = MODEL_NAME,
      generationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = firstOrderSchema
      },
      systemInstruction = content { text(FIRST_ORDER_SYSTEM_INSTRUCTION) },
    )
  }

  private val secondOrderSearchModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = MODEL_NAME,
      generationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = secondOrderSchema
      },
      systemInstruction = content { text(SECOND_ORDER_SYSTEM_INSTRUCTION) },
      tools = listOf(Tool.googleSearch()),
    )
  }

  private val secondOrderSearchPlainModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = MODEL_NAME,
      systemInstruction = content { text(SECOND_ORDER_SYSTEM_INSTRUCTION) },
      tools = listOf(Tool.googleSearch()),
    )
  }

  private val secondOrderCatalogModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = MODEL_NAME,
      generationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = secondOrderSchema
      },
      systemInstruction = content { text(SECOND_ORDER_SYSTEM_INSTRUCTION) },
    )
  }

  private val playlistModels = ConcurrentHashMap<PlaylistStyle, GenerativeModel>()

  private fun getPlaylistModel(style: PlaylistStyle): GenerativeModel {
    return playlistModels.getOrPut(style) {
      Firebase.ai.generativeModel(
        modelName = MODEL_NAME,
        generationConfig = generationConfig {
          responseMimeType = "application/json"
          responseSchema = playlistSchema
        },
        systemInstruction = content { text(playlistSystemInstruction(style)) },
      )
    }
  }

  // --- Call 1: First-Order Related Artists Research ---

  suspend fun researchFirstOrder(
    artistName: String,
    deezerRelated: List<String>,
    mbMemberOf: List<String>,
    mbAssociated: List<String>,
    mbTags: List<String>,
  ): FirstOrderAiResearch {
    val primaryPrompt = """
Research first-order related artists for: "$artistName"
Search site:allmusic.com for "$artistName" related artists (Similar To, Influenced By, Followers, Associated With, Member Of).
If AllMusic has fewer than 3 verified artists or is restricted, search site:last.fm for "$artistName" similar artists and tags, and cross-reference Wikipedia/Discogs for band memberships or side projects.
Return clean JSON matching the schema.
    """.trimIndent()

    val fallbackPrompt = """
Organize verified first-order related artists for: "$artistName" into AllMusic's five categories (Similar To, Influenced By, Followers, Associated With, Member Of) plus notable genre/style tags and side-project notes.
Live Google Search grounding is currently rate-limited, so ground your classification on these live catalog signals plus well-established music history (never fabricate connections):
- Live Deezer related artists: ${deezerRelated.ifEmpty { listOf("None listed") }.joinToString(", ")}
- Verified MusicBrainz Member Of / Band Members: ${mbMemberOf.ifEmpty { listOf("None listed") }.joinToString(", ")}
- Verified MusicBrainz Collaborations / Associated: ${mbAssociated.ifEmpty { listOf("None listed") }.joinToString(", ")}
- Verified MusicBrainz Genre/Style Tags: ${mbTags.ifEmpty { listOf("None listed") }.joinToString(", ")}
Set primarySource to "AllMusic + Catalog (Grounded)" and include a short transparencyNote explaining that live web search grounding was rate-limited so verified Deezer/MusicBrainz catalog context was used.
    """.trimIndent()

    val (json, sources) = executeTwoStageSearchCall(
      searchSchemaModel = firstOrderSearchModel,
      searchPlainModel = firstOrderSearchPlainModel,
      catalogModel = firstOrderCatalogModel,
      primaryPrompt = primaryPrompt,
      fallbackPrompt = fallbackPrompt,
      plainJsonFieldsHint = """{"primarySource":"","allMusic":{"similarTo":[],"influencedBy":[],"followers":[],"associatedWith":[],"memberOf":[]},"lastFmSimilar":[],"lastFmTags":[],"sideProjectNotes":[],"transparencyNote":""}""",
    )

    val allMusic = json.optJSONObject("allMusic")
    return FirstOrderAiResearch(
      primarySource = sanitizeNoEmDash(json.optString("primarySource").ifBlank { "AllMusic" }),
      similarTo = readStringArray(allMusic?.optJSONArray("similarTo"), cap = 12),
      influencedBy = readStringArray(allMusic?.optJSONArray("influencedBy"), cap = 12),
      followers = readStringArray(allMusic?.optJSONArray("followers"), cap = 12),
      associatedWith = readStringArray(allMusic?.optJSONArray("associatedWith"), cap = 12),
      memberOf = readStringArray(allMusic?.optJSONArray("memberOf"), cap = 12),
      lastFmSimilar = readStringArray(json.optJSONArray("lastFmSimilar"), cap = 14),
      lastFmTags = readStringArray(json.optJSONArray("lastFmTags"), cap = 10),
      sideProjectNotes = readStringArray(json.optJSONArray("sideProjectNotes"), cap = 6),
      transparencyNote = json.optString("transparencyNote")
        .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        ?.let(::sanitizeNoEmDash),
      sources = sources,
    )
  }

  // --- Call 2: Second-Order Extended Research ---

  suspend fun researchSecondOrder(
    centerArtistName: String,
    totalFirstOrderCount: Int,
    innerParents: List<Artist>,
    parentDeezerRelated: Map<Long, List<String>>,
  ): SecondOrderAiResearch {
    val parentListText = innerParents.mapIndexed { idx, parent ->
      val cat = parent.category ?: "Similar To"
      "${idx + 1}. ${parent.name} ($cat)"
    }.joinToString("\n")

    val primaryPrompt = """
Original seed artist (EXCLUDE from second-order discoveries): "$centerArtistName"
First-order artists to expand (${innerParents.size} of $totalFirstOrderCount total):
$parentListText
Search site:allmusic.com (and fallback site:last.fm) for related artists of each first-order artist above.
Return up to 24 verified second-order discoveries with exact lineage connections (highlighting recurring artists linked to 2+ first-order artists first).
    """.trimIndent()

    val catalogLines = innerParents.joinToString("\n") { parent ->
      val related = parentDeezerRelated[parent.id].orEmpty()
      "- ${parent.name} live catalog related: ${related.ifEmpty { listOf("None listed") }.joinToString(", ")}"
    }

    val fallbackPrompt = """
Original seed artist (EXCLUDE from second-order discoveries): "$centerArtistName"
First-order artists to expand (${innerParents.size} of $totalFirstOrderCount total):
$parentListText
Live Google Search grounding is currently rate-limited. Ground your second-order lineage mapping on these live Deezer catalog signals plus well-established music relationships (never fabricate connections):
$catalogLines
Return up to 24 verified second-order discoveries with exact lineage connections (highlighting recurring artists linked to 2+ first-order artists first). Use source "Deezer / Catalog" or "AllMusic" appropriately.
    """.trimIndent()

    val (json, sources) = executeTwoStageSearchCall(
      searchSchemaModel = secondOrderSearchModel,
      searchPlainModel = secondOrderSearchPlainModel,
      catalogModel = secondOrderCatalogModel,
      primaryPrompt = primaryPrompt,
      fallbackPrompt = fallbackPrompt,
      plainJsonFieldsHint = """{"expandedFirstOrderNames":[],"discoveries":[{"name":"","connections":[{"viaArtist":"","relationship":"","source":""}]}],"transparencyNote":""}""",
    )

    val expandedNames = readStringArray(json.optJSONArray("expandedFirstOrderNames"), cap = 12)
    val discoveriesArray = json.optJSONArray("discoveries")
    val discoveries = buildList {
      if (discoveriesArray != null) {
        for (i in 0 until discoveriesArray.length()) {
          val obj = discoveriesArray.optJSONObject(i) ?: continue
          val name = sanitizeNoEmDash(obj.optString("name"))
          if (name.isBlank()) continue
          val connsArray = obj.optJSONArray("connections")
          val connections = buildList {
            if (connsArray != null) {
              for (j in 0 until connsArray.length()) {
                val c = connsArray.optJSONObject(j) ?: continue
                val via = sanitizeNoEmDash(c.optString("viaArtist"))
                if (via.isBlank()) continue
                val rel = sanitizeNoEmDash(c.optString("relationship").ifBlank { "Similar To" })
                val src = sanitizeNoEmDash(c.optString("source").ifBlank { "AllMusic" })
                add(SecondOrderAiConnection(viaArtist = via, relationship = rel, source = src))
              }
            }
          }
          if (connections.isNotEmpty()) {
            add(SecondOrderAiDiscovery(name = name, connections = connections))
          }
        }
      }
    }

    return SecondOrderAiResearch(
      expandedFirstOrderNames = expandedNames,
      discoveries = discoveries,
      transparencyNote = json.optString("transparencyNote")
        .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        ?.let(::sanitizeNoEmDash),
      sources = sources,
    )
  }

  // --- Call 3: Curated 25-Track Playlist Builder (5 Vibes) ---

  suspend fun curatePlaylist(
    seedArtistName: String,
    style: PlaylistStyle,
    firstOrderNames: List<String>,
    secondOrderNames: List<String>,
    shuffleOffset: Int,
    excludeTracks: List<String>,
  ): List<CuratedTrackIdea> {
    val prompt = buildString {
      appendLine("Build a cohesive 25-track ${style.promptVerb} playlist seeded by: $seedArtistName.")
      appendLine("- Include 3 ${style.itemLabel} from $seedArtistName (orbitOrder: 0).")
      if (firstOrderNames.isNotEmpty()) {
        appendLine("- Include 1 to 2 ${style.itemLabel} each from these 1st-order related artists (orbitOrder: 1): ${firstOrderNames.joinToString(", ")}.")
      }
      if (secondOrderNames.isNotEmpty()) {
        appendLine("- Interleave 1 ${style.itemLabel} pick each from these 2nd-order related artists (orbitOrder: 2): ${secondOrderNames.joinToString(", ")}.")
      }
      if (shuffleOffset > 0) {
        appendLine("- This is reshuffle pass #$shuffleOffset: explore different albums, eras, and standout picks than before.")
      }
      if (excludeTracks.isNotEmpty()) {
        appendLine("- Do NOT repeat any of these previously picked tracks: ${excludeTracks.takeLast(50).joinToString("; ")}")
      }
    }.trim()

    val model = getPlaylistModel(style)
    val response = generateWithRetry(model, prompt)
    val rawText = response.text ?: throw IllegalStateException("Gemini returned an empty playlist response.")
    val json = parseJsonObject(rawText)
    val tracksArr = json.optJSONArray("tracks") ?: return emptyList()

    return buildList {
      for (i in 0 until tracksArr.length()) {
        val item = tracksArr.optJSONObject(i) ?: continue
        val artist = sanitizeNoEmDash(item.optString("artistName"))
        val title = sanitizeNoEmDash(item.optString("trackTitle"))
        if (artist.isBlank() || title.isBlank()) continue
        val album = sanitizeNoEmDash(item.optString("albumTitle"))
        val reason = sanitizeNoEmDash(item.optString("cutReason"))
        val order = item.optInt("orbitOrder", 1).coerceIn(0, 2)
        add(
          CuratedTrackIdea(
            artistName = artist,
            trackTitle = title,
            albumTitle = album,
            cutReason = reason,
            orbitOrder = order,
          )
        )
      }
    }
  }

  // --- Two-Stage Search Grounding + Catalog Fallback Execution Chain ---

  private suspend fun executeTwoStageSearchCall(
    searchSchemaModel: GenerativeModel,
    searchPlainModel: GenerativeModel,
    catalogModel: GenerativeModel,
    primaryPrompt: String,
    fallbackPrompt: String,
    plainJsonFieldsHint: String,
  ): Pair<JSONObject, List<ResearchSource>> {
    val now = System.currentTimeMillis()
    val inSearchCooldown = now < searchGroundingCooldownUntil.get()

    if (!inSearchCooldown) {
      try {
        val response = generateWithRetry(searchSchemaModel, primaryPrompt)
        val text = response.text
        if (!text.isNullOrBlank()) {
          val json = parseJsonObject(text)
          val sources = extractGroundingSources(response)
          return json to sources
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        val msg = e.message.orEmpty()
        Log.w(TAG, "Search-grounded structured call failed: $msg", e)
        when {
          isRateLimitError(msg) -> {
            searchGroundingCooldownUntil.set(System.currentTimeMillis() + SEARCH_COOLDOWN_MS)
          }
          isBadRequestError(msg) -> {
            // Retry once with Search Grounding without responseSchema/responseMimeType
            try {
              val plainPrompt = "$primaryPrompt\n\nReturn ONLY a single valid JSON object matching this shape ($plainJsonFieldsHint), with no markdown prose outside the JSON."
              val response = generateWithRetry(searchPlainModel, plainPrompt)
              val text = response.text
              if (!text.isNullOrBlank()) {
                val json = parseJsonObject(text)
                val sources = extractGroundingSources(response)
                return json to sources
              }
            } catch (plainErr: CancellationException) {
              throw plainErr
            } catch (plainErr: Exception) {
              val plainMsg = plainErr.message.orEmpty()
              Log.w(TAG, "Search-grounded plain JSON retry failed: $plainMsg", plainErr)
              if (isRateLimitError(plainMsg)) {
                searchGroundingCooldownUntil.set(System.currentTimeMillis() + SEARCH_COOLDOWN_MS)
              }
            }
          }
        }
      }
    }

    // Attempt 2: Catalog-Grounded Fallback without googleSearch tool
    val fallbackResponse = generateWithRetry(catalogModel, fallbackPrompt)
    val fallbackText = fallbackResponse.text
      ?: throw IllegalStateException("Gemini returned an empty catalog-grounded response.")
    val fallbackJson = parseJsonObject(fallbackText)
    return fallbackJson to emptyList()
  }

  private suspend fun generateWithRetry(
    model: GenerativeModel,
    prompt: String,
  ): GenerateContentResponse {
    var attempt = 0
    while (true) {
      try {
        return withTimeout(AI_TIMEOUT_MS) {
          model.generateContent(prompt)
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Firebase AI call timed out after ${AI_TIMEOUT_MS / 1000}s", e)
        throw IllegalStateException("AI music research timed out after 60 seconds. Please try again.", e)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        val msg = e.message.orEmpty()
        if (attempt == 0 && isUnavailableError(msg)) {
          attempt++
          Log.w(TAG, "Transient 503 from Firebase AI, retrying once in 600ms...")
          delay(600L)
          continue
        }
        Log.e(TAG, "Firebase AI generation failed", e)
        throw e
      }
    }
  }

  private fun extractGroundingSources(response: GenerateContentResponse): List<ResearchSource> {
    val chunks = response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks.orEmpty()
    val seenUris = LinkedHashSet<String>()
    return buildList {
      for (chunk in chunks) {
        val web = chunk.web ?: continue
        val uri = web.uri?.trim().orEmpty()
        if (!uri.startsWith("http://") && !uri.startsWith("https://")) continue
        if (!seenUris.add(uri)) continue
        val title = sanitizeNoEmDash(web.title?.trim().orEmpty().ifBlank { domainLabelFor(uri) })
        add(
          ResearchSource(
            uri = uri,
            title = title,
            domainLabel = domainLabelFor(uri),
          )
        )
        if (size >= 12) break
      }
    }
  }

  private fun domainLabelFor(uri: String): String {
    val host = runCatching { URI(uri).host?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
    return when {
      host.contains("allmusic") -> "AllMusic"
      host.contains("last.fm") -> "Last.fm"
      host.contains("wikipedia") -> "Wikipedia"
      host.contains("discogs") -> "Discogs"
      host.contains("musicbrainz") -> "MusicBrainz"
      host.contains("deezer") -> "Deezer"
      host.isNotBlank() -> host.removePrefix("www.")
      else -> "Web Source"
    }
  }

  private fun parseJsonObject(raw: String): JSONObject {
    val trimmed = raw.trim()
    runCatching { return JSONObject(trimmed) }
    val stripped = trimmed
      .removePrefix("```json")
      .removePrefix("```JSON")
      .removePrefix("```")
      .removeSuffix("```")
      .trim()
    runCatching { return JSONObject(stripped) }
    val start = stripped.indexOf('{')
    val end = stripped.lastIndexOf('}')
    if (start >= 0 && end > start) {
      return JSONObject(stripped.substring(start, end + 1))
    }
    throw IllegalStateException("Could not parse structured JSON from AI response.")
  }

  private fun readStringArray(array: JSONArray?, cap: Int): List<String> {
    if (array == null) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()
    for (i in 0 until array.length()) {
      val item = sanitizeNoEmDash(array.optString(i))
      if (item.isBlank()) continue
      val key = item.lowercase(Locale.US)
      if (seen.add(key)) {
        result.add(item)
        if (result.size >= cap) break
      }
    }
    return result
  }

  private fun isRateLimitError(msg: String): Boolean {
    return msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true)
  }

  private fun isBadRequestError(msg: String): Boolean {
    return msg.contains("400") || msg.contains("INVALID_ARGUMENT", ignoreCase = true)
  }

  private fun isUnavailableError(msg: String): Boolean {
    return msg.contains("503") || msg.contains("UNAVAILABLE", ignoreCase = true)
  }

  companion object {
    private val FIRST_ORDER_SYSTEM_INSTRUCTION = """
You are executing the @related-artists music research workflow with @music-backend source verification.
Primary Source Target (site:allmusic.com): Research the artist main AllMusic profile and /related breakdown across all five exact categories: Similar To, Influenced By, Followers, Associated With, and Member Of.
Fallback & Enrichment Targets (site:last.fm, site:en.wikipedia.org, site:discogs.com): Trigger a Last.fm similar-artists lookup (/music/<Artist-Slug>/+similar and +tags) whenever AllMusic lacks a profile, blocks access, or yields fewer than 3 verified related artists, and cross-reference Wikipedia/Discogs for verified side projects or band memberships.
Strict Rules:
- NEVER fabricate artist connections, albums, or unverified entries. Only include real, well-established musical relationships.
- Deduplicate entries within each category and omit empty categories by returning empty arrays.
- Be transparent in transparencyNote if any indexed AllMusic or Last.fm list appears partial or truncated.
- Avoid em-dashes and en-dashes everywhere; use standard hyphens (-) instead.
    """.trimIndent()

    private val SECOND_ORDER_SYSTEM_INSTRUCTION = """
You are executing Step 2 (--extended Second-Order Research) of the @related-artists workflow via @music-backend.
For each provided first-order artist, research their related artists on AllMusic first (Similar To, Influenced By, Followers), falling back to Last.fm (/music/<Artist-Slug>/+similar) whenever AllMusic cannot be retrieved.
Strict Rules:
- EXCLUDE the original primary seed artist and exclude any of the already-listed first-order artists from discoveries.
- Identify recurring second-order discoveries (artists linked to two or more first-order artists) as well as notable unique lineage discoveries.
- For every connection, record the exact connecting first-order artist (viaArtist), relationship type (Similar To, Influenced By, Followers, Associated With, or Similar Artists), and source (AllMusic or Last.fm).
- NEVER fabricate artists or connections. Only return verified connections found in search results.
- Avoid em-dashes and en-dashes; use standard hyphens (-) only.
    """.trimIndent()

    private fun playlistSystemInstruction(style: PlaylistStyle): String = when (style) {
      PlaylistStyle.DEEP_CUTS -> """
You are an obsessive music crate-digger curating a YouTube Music playlist that strictly emphasizes DEEP CUTS.
Rules for Deep Cuts curation:
Strictly AVOID each artist top 3 to 5 biggest radio hits, chart singles, or most-streamed signature songs.
Prioritize beloved non-single album tracks, late-album standouts, cult fan favorites, standout B-sides, and underrated catalog gems.
Only recommend real, released songs that actually exist in each artist discography.
Keep cutReason crisp (3 to 7 words) explaining the deep cut vibe or album placement.
Avoid em-dashes and en-dashes everywhere; use standard hyphens (-) only.
      """.trimIndent()

      PlaylistStyle.LIVE -> """
You are a concert archivist curating a YouTube Music playlist of standout LIVE performances.
Rules for Live curation:
Prioritize iconic live album recordings, celebrated concert versions, unplugged/acoustic sessions, BBC/KEXP/Tiny Desk live cuts, and legendary onstage renditions.
Favor inspired live renditions and fan-favorite live cuts over generic studio singles.
Put the live album, venue, or session name in albumTitle when known (e.g., "Live at Red Rocks", "MTV Unplugged", "From the Basement").
Only recommend real songs performed live by each artist.
Keep cutReason crisp (3 to 7 words) describing the live energy or session.
Avoid em-dashes and en-dashes everywhere; use standard hyphens (-) only.
      """.trimIndent()

      PlaylistStyle.HIGH_ENERGY -> """
You are a music curator building a HIGH ENERGY YouTube Music playlist built for momentum and intensity.
Rules for High Energy curation:
Prioritize uptempo, driving, loud, propulsive, anthemic, or adrenaline-fueled tracks from each artist.
Avoid slow ballads or ambient interludes; favor punchy album standouts and deep energetic cuts alongside peak-intensity favorites.
Only recommend real, released songs that actually exist in each artist discography.
Keep cutReason crisp (3 to 7 words) highlighting the tempo, riff, or energy.
Avoid em-dashes and en-dashes everywhere; use standard hyphens (-) only.
      """.trimIndent()

      PlaylistStyle.CHILL -> """
You are a late-night music selector curating a CHILL YouTube Music playlist.
Rules for Chill curation:
Prioritize mellow, atmospheric, downtempo, acoustic, dreamy, warm, and laid-back tracks from each artist.
Avoid aggressive or chaotic tracks; favor immersive album cuts, gentle closers, and slow-burn gems.
Only recommend real, released songs that actually exist in each artist discography.
Keep cutReason crisp (3 to 7 words) describing the mellow mood or texture.
Avoid em-dashes and en-dashes everywhere; use standard hyphens (-) only.
      """.trimIndent()

      PlaylistStyle.FOCUS -> """
You are a flow-state music curator crafting a FOCUS YouTube Music playlist for deep work, reading, or studying.
Rules for Focus curation:
Prioritize instrumentals, steady hypnotic grooves, motorik pulses, ambient textures, post-rock builds, and minimal-vocal or unobtrusive album cuts.
Avoid jarring tempo shifts, abrasive screaming, or distracting novelty hooks; favor cohesive sonic flow and steady momentum.
Only recommend real, released songs that actually exist in each artist discography.
Keep cutReason crisp (3 to 7 words) highlighting the steady groove, texture, or instrumental focus.
Avoid em-dashes and en-dashes everywhere; use standard hyphens (-) only.
      """.trimIndent()
    }
  }
}
