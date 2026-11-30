package com.surikaks.grenade.data

import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.domain.LastDraw
import com.surikaks.grenade.domain.Player
import com.surikaks.grenade.domain.RevealedHand
import com.surikaks.grenade.domain.RoundResult
import com.surikaks.grenade.domain.ScoreChange
import com.surikaks.grenade.domain.Settings
import org.json.JSONArray
import org.json.JSONObject

/** Reads a string that may be absent or JSON null, returning "" in both cases. */
private fun JSONObject.optText(key: String): String = if (isNull(key)) "" else optString(key, "")

/** Maps every object in a JSON array, treating a missing array as empty. */
private fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T): List<T> =
    if (this == null) emptyList() else (0 until length()).map { transform(getJSONObject(it)) }

private fun parseCard(json: JSONObject) = Card(json.getString("id"), json.getString("suit"), json.getInt("rank"))

private fun parseHand(json: JSONObject): RevealedHand {
    val score = json.getJSONObject("scoring")
    return RevealedHand(
        name = json.getString("name"),
        total = json.getInt("total"),
        hand = json.optJSONArray("hand").mapObjects(::parseCard),
        scoring = ScoreChange(
            before = score.getInt("before"),
            added = score.getInt("added"),
            wasHalved = score.getBoolean("halved"),
            after = score.getInt("after"),
            isOut = score.getBoolean("out"),
        ),
    )
}

private fun parseResult(json: JSONObject) = RoundResult(
    declarer = json.optText("declarer"),
    total = json.optInt("total"),
    wasCaught = json.optBoolean("caught"),
    hands = json.optJSONArray("hands").mapObjects(::parseHand),
)

private fun parsePlayer(json: JSONObject) = Player(
    id = json.getString("id"),
    name = json.getString("name"),
    score = json.getInt("score"),
    isOut = json.getBoolean("out"),
    isConnected = json.getBoolean("connected"),
    count = json.getInt("count"),
)

private fun parseLastDraw(json: JSONObject) = LastDraw(
    byId = json.optText("by"),
    source = json.optText("source"),
    card = json.optJSONObject("card")?.let(::parseCard),
    seq = json.optLong("seq"),
)

/** Converts the server's `state` event payload into an immutable [Game]. Throws on malformed input. */
fun parseGame(json: JSONObject): Game {
    val settings = json.optJSONObject("settings") ?: JSONObject()
    return Game(
        code = json.getString("code"),
        hostId = json.getString("host"),
        myId = json.getString("me"),
        phase = json.getString("phase"),
        stage = json.optText("stage"),
        round = json.optInt("round"),
        turnId = json.optText("turn"),
        message = json.optText("message"),
        settings = Settings(
            scoreOthers = settings.optBoolean("scoreOthers", true),
            declareTiming = settings.optString("declareTiming", Settings.DECLARE_BEFORE),
        ),
        deckCount = json.optInt("deckCount"),
        available = json.optJSONArray("available").mapObjects(::parseCard),
        pending = json.optJSONArray("pending").mapObjects(::parseCard),
        hand = json.optJSONArray("hand").mapObjects(::parseCard),
        players = json.optJSONArray("players").mapObjects(::parsePlayer),
        result = json.optJSONObject("result")?.let(::parseResult),
        winnerId = json.optText("winner"),
        lastDraw = json.optJSONObject("lastDraw")?.let(::parseLastDraw),
    )
}
