package com.xander.files.ui.analyzer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xander.files.R
import kotlin.random.Random

/** One sprite pixel, in dp. */
private const val PX = 2.5f

/** What the butler has to clear; [lift] (dp) is the gap under a flying one. */
private enum class Thing(val frames: List<Array<String>>) {
    TEAPOT(listOf(TEAPOT_S)), SUITCASE(listOf(SUITCASE_S)), CACTUS(listOf(CACTUS_S)), CRATES(listOf(CRATE_S)), CRATES_TALL(listOf(CRATE_S)),
    VACUUM(listOf(VACUUM_S)), GULL_LOW(listOf(GULL_A_S, GULL_B_S)), GULL_HIGH(listOf(GULL_A_S, GULL_B_S));
    val stack get() = if (this == CRATES_TALL) 2 else 1
    val w get() = frames[0].maxOf { it.length } * PX
    val h get() = frames[0].size * PX * stack
}

private class Obstacle(var x: Float, val thing: Thing, val lift: Float)

private val SKY = Color(0xFFA8D8F0); private val SKY_LOW = Color(0xFFC8E8F6); private val HILL = Color(0xFF8CC48A); private val HILL_DARK = Color(0xFF6FAE6D)
private val GRASS = Color(0xFF5DA84E); private val DIRT = Color(0xFFB07B45); private val DIRT_DARK = Color(0xFF8A5C30); private val CLOUD = Color(0xFFFFFFFF)

/**
 * A pixel-art runner to play while storage is scanned: a chibi dingo butler, tray in paw, hops over teapots,
 * suitcases, cacti, crates and robot vacuums and keeps his head down under high gulls. Tap to hop, hold to jump
 * higher. The timer shows how long the scan has kept you waiting.
 */
@Composable
fun WaitingGame(modifier: Modifier = Modifier) {
    val prefs = LocalContext.current.getSharedPreferences("waiting_game", 0)
    val openedAt = remember { System.currentTimeMillis() }
    var score by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(prefs.getInt("best", 0)) }
    var over by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) } // ticks every frame so the Canvas redraws
    val s = remember { object { var y = 0f; var vy = 0f; var held = false; var dist = 0f; var spawn = 0f; var unit = 1f; var w = 1f; var run = 0f
        val obstacles = ArrayList<Obstacle>() } }

    fun restart() { s.obstacles.clear(); s.y = 0f; s.vy = 0f; s.dist = 0f; s.spawn = 0f; score = 0; over = false; started = true }
    fun press() {
        s.held = true
        when { over -> restart(); !started -> { started = true; s.vy = 660f * s.unit }; s.y == 0f -> s.vy = 660f * s.unit }
    }
    fun release() { s.held = false; if (s.vy > 260f * s.unit) s.vy = 260f * s.unit } // let go early = small hop

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now; frame = now
            if (!started || over) return@withFrameNanos
            val u = s.unit
            val speed = (240f + score * 1.1f).coerceAtMost(580f) * u
            val gravity = if (s.held && s.vy > 0) 1500f else 2300f
            s.vy -= gravity * u * dt; s.y = (s.y + s.vy * dt).coerceAtLeast(0f); if (s.y == 0f && s.vy < 0) s.vy = 0f
            s.run += speed * dt
            s.obstacles.forEach { it.x -= speed * dt }
            s.obstacles.removeAll { it.x < -80f * u }
            s.spawn -= speed * dt
            if (s.spawn <= 0f) {
                val pool = if (score < 15) Thing.entries.filter { it != Thing.CRATES_TALL && it != Thing.GULL_HIGH } else Thing.entries
                val t = pool[Random.nextInt(pool.size)]
                val lift = when (t) { Thing.GULL_LOW -> 20f + Random.nextInt(14); Thing.GULL_HIGH -> 64f + Random.nextInt(8); else -> 0f }
                s.obstacles += Obstacle(s.w + 30f * u, t, lift)
                s.spawn = speed * (0.75f + Random.nextFloat() * 0.9f) // never closer than one full jump
            }
            s.dist += speed * dt; score = (s.dist / (40f * u)).toInt()
            // Hit box: body and head, a little inside the drawn outline so near misses count as misses.
            val left = (24f + 3 * PX) * u; val right = (24f + 15 * PX) * u; val bottom = s.y; val top = s.y + 20 * PX * u
            if (s.obstacles.any { o -> o.x + PX * u < right && o.x + (o.thing.w - PX) * u > left && bottom < (o.lift + o.thing.h - PX) * u && top > (o.lift + PX) * u }) {
                over = true
                if (score > best) { best = score; prefs.edit().putInt("best", best).apply() }
            }
        }
    }

    Box(modifier.background(SKY).pointerInput(Unit) { detectTapGestures(onPress = { press(); tryAwaitRelease(); release() }) }) {
        Canvas(Modifier.matchParentSize()) {
            frame // read so every frame redraws
            s.w = size.width; s.unit = density
            val u = density; val p = PX * u
            val ground = (size.height * 0.8f / p).toInt() * p
            drawRect(SKY_LOW, Offset(0f, ground - 70f * u), Size(size.width, 70f * u))
            // Pixel clouds and hills drift slower than the ground.
            for (i in -1..3) {
                val cx = ((i * 230f * u - (s.run * 0.06f) % (230f * u) + 40f * u) / p).toInt() * p
                val cy = ground - 150f * u + (i and 1) * 28f * u
                drawRect(CLOUD, Offset(cx, cy), Size(16 * p, 3 * p)); drawRect(CLOUD, Offset(cx + 3 * p, cy - 2 * p), Size(7 * p, 2 * p))
            }
            for (i in -1..5) {
                val hx = ((i * 150f * u - (s.run * 0.2f) % (150f * u)) / p).toInt() * p
                for (step in 0 until 8) drawRect(if (step == 7) HILL_DARK else HILL, Offset(hx + step * 3 * p, ground - (8 - kotlin.math.abs(step - 4)) * 2 * p), Size(3 * p, (8 - kotlin.math.abs(step - 4)) * 2 * p))
            }
            drawRect(GRASS, Offset(0f, ground), Size(size.width, 2 * p))
            drawRect(DIRT, Offset(0f, ground + 2 * p), Size(size.width, size.height - ground))
            for (i in 0..(size.width / (12 * p)).toInt() + 1) {
                val dx = ((i * 12 * p - s.run % (12 * p)) / p).toInt() * p
                drawRect(DIRT_DARK, Offset(dx, ground + 5 * p), Size(2 * p, p)); drawRect(DIRT_DARK, Offset(dx + 6 * p, ground + 9 * p), Size(p, p))
            }
            for (o in s.obstacles) {
                val spr = o.thing.frames[if (o.thing.frames.size > 1) ((s.run / (24f * u)).toInt() and 1) else 0]
                val x = (o.x / p).toInt() * p
                for (k in 0 until o.thing.stack) sprite(spr, x, ground - o.lift * u - (k + 1) * spr.size * p, p)
            }
            val legs = when { s.y > 0f -> JUMP_S; ((s.run / (22f * u)).toInt() and 1) == 0 -> RUN_A_S; else -> RUN_B_S }
            val bx = 24f * u; val top = ((ground - s.y) / p).toInt() * p - (HEAD_S.size + BODY_S.size + legs.size) * p
            sprite(HEAD_S, bx, top, p); sprite(BODY_S, bx, top + HEAD_S.size * p, p); sprite(legs, bx, top + (HEAD_S.size + BODY_S.size) * p, p)
        }
        val wasted = ((System.currentTimeMillis() - openedAt) / 1000).also { frame }
        Text(stringResource(R.string.game_time_wasted, wasted / 60, wasted % 60), style = MaterialTheme.typography.labelLarge, color = Color(0xFF1B1A1F),
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).background(Color.White.copy(alpha = 0.75f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
        Text("$score  ·  ${stringResource(R.string.game_best, best)}", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1B1A1F),
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color.White.copy(alpha = 0.75f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
        if (!started || over) Text(stringResource(if (over) R.string.game_over else R.string.game_start), style = MaterialTheme.typography.titleMedium, color = Color(0xFF1B1A1F),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp, start = 16.dp, end = 16.dp).background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(12.dp))
    }
}

/** Draws a character-grid sprite with its top-left at ([x], [y]), [p] px per sprite pixel. */
private fun DrawScope.sprite(rows: Array<String>, x: Float, y: Float, p: Float) {
    for ((j, row) in rows.withIndex()) for ((i, c) in row.withIndex()) PALETTE[c]?.let { drawRect(it, Offset(x + i * p, y + j * p), Size(p + 0.5f, p + 0.5f)) }
}

// Generated from the sprite grids (one character = one pixel, '.' = transparent).
private val PALETTE = mapOf(
    'o' to Color(0xFF1B1A1F),
    'f' to Color(0xFFD9893B),
    'd' to Color(0xFFB06423),
    'l' to Color(0xFFF6DDB8),
    'k' to Color(0xFF2A2B35),
    'g' to Color(0xFF4E5262),
    'w' to Color(0xFFFAFAFA),
    'r' to Color(0xFFC62828),
    's' to Color(0xFFC9CED6),
    'S' to Color(0xFF969CA6),
    'n' to Color(0xFF141418),
    'e' to Color(0xFF141418),
    'h' to Color(0xFFFFFFFF),
    't' to Color(0xFF3BA7A0),
    'T' to Color(0xFF237873),
    'b' to Color(0xFF8D5A2B),
    'B' to Color(0xFF5D3A1A),
    'y' to Color(0xFFE0B25A),
    'c' to Color(0xFF3E8E41),
    'C' to Color(0xFF28642D),
    'p' to Color(0xFFC0623A),
    'P' to Color(0xFF8C4123),
    'x' to Color(0xFFB07B45),
    'X' to Color(0xFF7A5128),
    'v' to Color(0xFF464A52),
    'V' to Color(0xFF6E7480),
    'q' to Color(0xFF4CAF50),
    'u' to Color(0xFFECEFF1),
    'U' to Color(0xFF90A4AE),
    'a' to Color(0xFFFFB300),
)
private val HEAD_S = arrayOf(
    "..o.......o...........",
    ".ofo.....ofo..........",
    ".oflo...oflo..........",
    ".offfoooofffo.........",
    "offffffffffffo........",
    "offffffffffffo........",
    "offffffffhefffoooo....",
    "offffffffeeffffffffo..",
    "offffffffffffffffffno.",
    "offffffllllllllllloo..",
    ".offfflllllllllloo....",
    "..offflllllllloo..oo..",
    "...oooooooooooo..osso.",
)
private val BODY_S = arrayOf(
    "....okkwrrwkko..ossso.",
    "...okkkwwwwkkko.ssssss",
    "..fokkkwwwwkkkwwoSSSS.",
    ".flokkkwwwwkkkko......",
    "..ffokkkwwkkkko.......",
    "....okkkkkkkkko.......",
)
private val RUN_A_S = arrayOf(
    "....oggo..oggo........",
    "...oggo....oggo.......",
    "..onnno....onnno......",
)
private val RUN_B_S = arrayOf(
    ".....oggoggo..........",
    ".....oggoggo..........",
    ".....onnoonno.........",
)
private val JUMP_S = arrayOf(
    "....oggggggo..........",
    "...onnno.onnno........",
    "......................",
)
private val TEAPOT_S = arrayOf(
    ".....oo.....",
    "....oTTo....",
    "..oottttoo..",
    "o.otttttto.o",
    "oootttttttoo",
    "o.ottTtttto.",
    "..otttttto..",
    "...oooooo...",
)
private val SUITCASE_S = arrayOf(
    "....oooo....",
    "....o..o....",
    "oooooooooooo",
    "obbybbbbybbo",
    "obbybbbbybbo",
    "oBByBBBByBBo",
    "obbybbbbybbo",
    "oooooooooooo",
)
private val CACTUS_S = arrayOf(
    "...oo...",
    "..occo..",
    "o.occo..",
    "cooccooo",
    "ccoccocc",
    ".ooccoo.",
    "...cco..",
    "..occo..",
    "..occo..",
    "oooooooo",
    "opppppPo",
    ".oppppo.",
    ".oPPPPo.",
    "..oooo..",
)
private val CRATE_S = arrayOf(
    "oooooooooo",
    "oxxxxxxxXo",
    "oXxxxxxXxo",
    "oxXxxxXxxo",
    "oxxXxXxxxo",
    "oxxxXxxxxo",
    "oxxXxXxxxo",
    "oxXxxxXxxo",
    "oXxxxxxXxo",
    "oooooooooo",
)
private val VACUUM_S = arrayOf(
    "...oooooooo...",
    ".ooVVVVqVVVoo.",
    "ovvvvvvvvvvvvo",
    ".oooooooooooo.",
)
private val GULL_A_S = arrayOf(
    "......oo......",
    ".....oUUo.....",
    "....oUUUo.....",
    "..oooUUUooo...",
    "aaoeuuuuuuuoo.",
    ".oouuuuuuuuuuo",
    "...ooooooooo..",
    "..............",
)
private val GULL_B_S = arrayOf(
    "..............",
    "..............",
    "..............",
    "..ooooooooo...",
    "aaoeuuuuuuuoo.",
    ".oouuuUUUuuuuo",
    "...ooUUUoooo..",
    ".....oUUo.....",
)
