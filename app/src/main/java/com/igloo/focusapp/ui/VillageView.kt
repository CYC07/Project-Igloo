package com.igloo.focusapp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import com.igloo.focusapp.R
import com.igloo.focusapp.data.SessionManager
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

class VillageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    data class IglooType(
        val id: String,
        val displayName: String,
        val drawableRes: Int,
        val cost: Int
    )

    private enum class BearState { ROAMING, RETURNING, IDLE, EMERGING, ENTERING }

    private class Bear(
        val home: PointF,
        val homeIso: PointF,
        var pos: PointF,
        var isoPos: PointF,
        var targetIso: PointF,
        var state: BearState,
        var stateTimer: Int,
        var roamTimer: Int,
        var lastDx: Float = 0f,
        var lastDy: Float = 1f,
        var alpha: Int = 255,
        val bobOffset: Int = Random.nextInt(0, 360)
    )

    private class IglooSlot(
        val type: IglooType,
        val center: PointF,
        val rect: RectF,
        val baseRect: RectF, // Footprint for collision
        var unlocked: Boolean,
        val bears: MutableList<Bear> = mutableListOf()
    )

    companion object {
        val IGLOO_TYPES = listOf(
            IglooType("bridge",         "Bridge Igloo",    R.drawable.igloo_bridge,         0),
            IglooType("tower",          "Tower Igloo",     R.drawable.igloo_tower,          30),
            IglooType("mushroom",       "Mushroom",        R.drawable.igloo_mushroom,       80),
            IglooType("treehouse",      "Treehouse",       R.drawable.igloo_treehouse,      150),
            IglooType("castle",         "Castle",          R.drawable.igloo_castle,         250),
            IglooType("pyramid",        "Pyramid",         R.drawable.igloo_pyramid,        400),
            IglooType("cube",           "Cube",            R.drawable.igloo_cube,           600),
            IglooType("crystal_palace", "Crystal Palace",  R.drawable.igloo_crystal_palace, 850),
            IglooType("library",        "Library",         R.drawable.igloo_library,        1200),
            IglooType("steampunk",      "Steampunk",       R.drawable.igloo_steampunk,      1600),
            IglooType("underwater",     "Underwater",      R.drawable.igloo_underwater,     2000),
            IglooType("volcano",        "Volcano",         R.drawable.igloo_volcano,        2500),
            IglooType("spaceship",      "Spaceship",       R.drawable.igloo_spaceship,      3500)
        )

        private const val TICK_MS = 50L 
        private const val BEAR_SPEED = 2.2f
        private const val BOB_AMPLITUDE = 3f
        private const val ROT_AMPLITUDE_DEG = 3f
        private const val BEARS_PER_IGLOO = 2
        private const val BEAR_MIN_SEP = 28f 
        private const val FADE_SPEED = 18
    }

    private val session = SessionManager.getInstance(context.applicationContext)

    private val slots = mutableListOf<IglooSlot>()
    private var tickCount = 0
    private val handler = Handler(Looper.getMainLooper())

    private val iglooBitmaps = mutableMapOf<Int, Bitmap>()
    private val bearFront: Bitmap by lazy { decode(R.drawable.bear_front, bearSizeBase.toInt()) }
    private val bearBack: Bitmap by lazy { decode(R.drawable.bear_back, bearSizeBase.toInt()) }
    private val bearLeft: Bitmap by lazy { decode(R.drawable.bear_left, bearSizeBase.toInt()) }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F0F4F8") }
    private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2E5291")
        strokeWidth = dp(1.2f)
        style = Paint.Style.STROKE
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(3f), dp(3f)), 0f)
        alpha = 100
    }
    private val gridFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D5DCE9")
    }
    private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    var onBalanceChanged: (() -> Unit)? = null

    private val iglooSizeBase: Float get() = dp(84f)
    private val bearSizeBase: Float get() = dp(28f)
    private var dynamicIglooSize = 0f
    private var dynamicBearSize = 0f

    // Isometric parameters
    private var isoOriginX = 0f
    private var isoOriginY = 0f
    private var isoScale = 0f
    private var gridSize = 2 // Dynamic: 2x2 to 5x5
    private var currentVillageIndex = 0

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            invalidate()
            handler.postDelayed(this, TICK_MS)
        }
    }

    init {
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, TICK_MS)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(ticker)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            updateDynamicScale(w, h)
            buildLayout(w, h)
        }
    }

    private fun updateDynamicScale(w: Int, h: Int) {
        val unlockedIds = session.getUnlockedIgloos(currentVillageIndex)
        val numOwned = unlockedIds.size.coerceAtLeast(1)
        
        // Calculate grid size (2x2 to 5x5)
        gridSize = kotlin.math.ceil(kotlin.math.sqrt(numOwned.toFloat())).toInt().coerceIn(2, 5)
        
        isoOriginX = w / 2f
        // Scale reduces as grid grows to fit everything
        val scaleFactor = 1.0f / (gridSize * 0.8f)
        isoScale = w * 0.63f * scaleFactor
        isoOriginY = h * 0.5f - (isoScale * gridSize * 0.25f)

        // Dynamically shrink items as we zoom out
        val itemScale = (4.0f / (gridSize + 2)).coerceIn(0.5f, 1.0f)
        val oldIglooSize = dynamicIglooSize
        dynamicIglooSize = iglooSizeBase * itemScale
        dynamicBearSize = bearSizeBase * itemScale

        // Clear cache if size changes significantly to re-decode at better resolution
        if (abs(oldIglooSize - dynamicIglooSize) > 1f) {
            iglooBitmaps.clear()
        }
    }

    private fun toScreen(isoX: Float, isoY: Float): PointF {
        val x = isoOriginX + (isoX - isoY) * isoScale
        val y = isoOriginY + (isoX + isoY) * isoScale * 0.5f
        return PointF(x, y)
    }

    private fun buildLayout(w: Int, h: Int, savedState: String? = null) {
        slots.clear()
        val ownedIds = session.getUnlockedIgloos(currentVillageIndex)
        
        if (ownedIds.isEmpty()) return

        // Create slots for all owned igloos (duplicates allowed)
        ownedIds.forEachIndexed { i, id ->
            val type = IGLOO_TYPES.find { it.id == id } ?: IGLOO_TYPES[0]
            val row = (i / gridSize) + 0.5f
            val col = (i % gridSize) + 0.5f
            val screenPos = toScreen(row * 0.5f, col * 0.5f)
            
            val half = dynamicIglooSize / 2f
            val rect = RectF(screenPos.x - half, screenPos.y - half, screenPos.x + half, screenPos.y + half)
            
            val baseW = dynamicIglooSize * 0.45f
            val baseH = dynamicIglooSize * 0.3f
            val baseRect = RectF(screenPos.x - baseW/2, screenPos.y - baseH/2, screenPos.x + baseW/2, screenPos.y + baseH/2)

            val slot = IglooSlot(
                type = type,
                center = screenPos,
                rect = rect,
                baseRect = baseRect,
                unlocked = true
            )
            slots.add(slot)
        }

        if (savedState != null) {
            loadStateFromJson(savedState)
        } else {
            slots.forEachIndexed { i, slot ->
                val row = (i / gridSize) + 0.5f
                val col = (i % gridSize) + 0.5f
                spawnBearsFor(slot, row * 0.5f, col * 0.5f)
            }
        }
    }

    fun saveState(): String {
        val array = JSONArray()
        slots.forEachIndexed { slotIdx, slot ->
            slot.bears.forEach { bear ->
                val obj = JSONObject()
                obj.put("slotIdx", slotIdx)
                obj.put("posX", bear.pos.x.toDouble())
                obj.put("posY", bear.pos.y.toDouble())
                obj.put("isoX", bear.isoPos.x.toDouble())
                obj.put("isoY", bear.isoPos.y.toDouble())
                obj.put("targetIsoX", bear.targetIso.x.toDouble())
                obj.put("targetIsoY", bear.targetIso.y.toDouble())
                obj.put("state", bear.state.name)
                obj.put("stateTimer", bear.stateTimer)
                obj.put("roamTimer", bear.roamTimer)
                obj.put("alpha", bear.alpha)
                array.put(obj)
            }
        }
        return array.toString()
    }

    private fun loadStateFromJson(json: String) {
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val slotIdx = obj.getInt("slotIdx")
                if (slotIdx >= slots.size) continue
                
                val slot = slots[slotIdx]
                val bear = Bear(
                    home = PointF(slot.center.x, slot.center.y + dp(3f)),
                    homeIso = PointF(0f, 0f), // will be updated below
                    pos = PointF(obj.getDouble("posX").toFloat(), obj.getDouble("posY").toFloat()),
                    isoPos = PointF(obj.getDouble("isoX").toFloat(), obj.getDouble("isoY").toFloat()),
                    targetIso = PointF(obj.getDouble("targetIsoX").toFloat(), obj.getDouble("targetIsoY").toFloat()),
                    state = BearState.valueOf(obj.getString("state")),
                    stateTimer = obj.getInt("stateTimer"),
                    roamTimer = obj.getInt("roamTimer"),
                    alpha = obj.getInt("alpha")
                )
                // Set homeIso based on slot's current grid position
                val row = (slotIdx / gridSize) + 0.5f
                val col = (slotIdx % gridSize) + 0.5f
                bear.homeIso.set(row * 0.5f, col * 0.5f)
                
                slot.bears.add(bear)
            }
        } catch (e: Exception) {
            // Fallback to default spawn if JSON is malformed
            slots.forEachIndexed { i, slot ->
                val row = (i / gridSize) + 0.5f
                val col = (i % gridSize) + 0.5f
                spawnBearsFor(slot, row * 0.5f, col * 0.5f)
            }
        }
    }

    fun setVillage(index: Int, stateJson: String? = null) {
        currentVillageIndex = index
        updateDynamicScale(width, height)
        buildLayout(width, height, stateJson)
        invalidate()
    }

    /** Display a fixed list of igloos (read-only mode for friends) */
    fun setRemoteVillage(iglooIds: List<String>) {
        slots.clear()
        
        // Calculate grid size for the remote village
        gridSize = kotlin.math.ceil(kotlin.math.sqrt(iglooIds.size.toFloat())).toInt().coerceIn(2, 5)
        
        // Use standard scale logic
        updateDynamicScale(width, height) 

        iglooIds.forEachIndexed { i, id ->
            val type = IGLOO_TYPES.find { it.id == id } ?: IGLOO_TYPES[0]
            val row = (i / gridSize) + 0.5f
            val col = (i % gridSize) + 0.5f
            val screenPos = toScreen(row * 0.5f, col * 0.5f)
            
            val half = dynamicIglooSize / 2f
            val rect = RectF(screenPos.x - half, screenPos.y - half, screenPos.x + half, screenPos.y + half)
            
            val baseW = dynamicIglooSize * 0.45f
            val baseH = dynamicIglooSize * 0.3f
            val baseRect = RectF(screenPos.x - baseW/2, screenPos.y - baseH/2, screenPos.x + baseW/2, screenPos.y + baseH/2)

            val slot = IglooSlot(
                type = type,
                center = screenPos,
                rect = rect,
                baseRect = baseRect,
                unlocked = true
            )
            spawnBearsFor(slot, row * 0.5f, col * 0.5f)
            slots.add(slot)
        }
        invalidate()
    }

    private fun spawnBearsFor(slot: IglooSlot, isoX: Float, isoY: Float) {
        slot.bears.clear()
        repeat(BEARS_PER_IGLOO) {
            val home = PointF(slot.center.x, slot.center.y)
            val doorPos = PointF(home.x, home.y + dp(3f))
            slot.bears.add(
                Bear(
                    home = doorPos,
                    homeIso = PointF(isoX, isoY),
                    pos = PointF(doorPos.x, doorPos.y),
                    isoPos = PointF(isoX, isoY),
                    targetIso = PointF(isoX, isoY),
                    state = BearState.IDLE,
                    stateTimer = Random.nextInt(20, 100),
                    roamTimer = 0,
                    alpha = 0
                )
            )
        }
    }

    private fun randomGridTarget(): PointF {
        // Max coordinate is gridSize * 0.5
        val x = Random.nextInt(0, gridSize * 2 + 1) * 0.25f
        val y = Random.nextInt(0, gridSize * 2 + 1) * 0.25f
        return PointF(x, y)
    }

    private fun tick() {
        tickCount++
        
        // 1. Core Movement & State
        for (slot in slots) {
            for (bear in slot.bears) {
                stepBear(bear)
            }
        }

        // 2. Separation (only when roaming)
        val allBears = slots.flatMap { it.bears }
        val minDist = dp(BEAR_MIN_SEP)
        for (i in allBears.indices) {
            val b1 = allBears[i]
            if (b1.alpha < 200 || b1.state != BearState.ROAMING) continue
            for (j in i + 1 until allBears.size) {
                val b2 = allBears[j]
                if (b2.alpha < 200 || b2.state != BearState.ROAMING) continue
                val dx = b1.pos.x - b2.pos.x
                val dy = b1.pos.y - b2.pos.y
                val distSq = dx * dx + dy * dy
                if (distSq < minDist * minDist && distSq > 0.1f) {
                    val dist = hypot(dx, dy)
                    val force = (minDist - dist) * 0.05f
                    b1.pos.x += (dx / dist) * force
                    b1.pos.y += (dy / dist) * force
                }
            }
        }
    }

    private fun stepBear(bear: Bear) {
        when (bear.state) {
            BearState.IDLE -> {
                bear.alpha = 0
                bear.stateTimer--
                if (bear.stateTimer <= 0) {
                    bear.state = BearState.EMERGING
                    bear.pos.x = bear.home.x
                    bear.pos.y = bear.home.y
                    bear.isoPos = PointF(bear.homeIso.x, bear.homeIso.y)
                }
            }
            BearState.EMERGING -> {
                bear.alpha = (bear.alpha + FADE_SPEED).coerceAtMost(255)
                if (bear.alpha >= 255) {
                    bear.state = BearState.ROAMING
                    bear.targetIso = randomGridTarget()
                    bear.roamTimer = Random.nextInt(6, 16)
                }
            }
            BearState.ROAMING -> {
                bear.alpha = 255
                val arrived = moveAlongGrid(bear, bear.targetIso)
                if (arrived) {
                    bear.roamTimer--
                    if (bear.roamTimer <= 0) {
                        bear.state = BearState.RETURNING
                        bear.targetIso = bear.homeIso
                    } else {
                        bear.targetIso = randomGridTarget()
                    }
                }
            }
            BearState.RETURNING -> {
                bear.alpha = 255
                val arrived = moveAlongGrid(bear, bear.homeIso)
                if (arrived) {
                    // One final step from intersection to door
                    val doorArrived = moveToward(bear, bear.home)
                    if (doorArrived) bear.state = BearState.ENTERING
                }
            }
            BearState.ENTERING -> {
                bear.alpha = (bear.alpha - FADE_SPEED).coerceAtLeast(0)
                if (bear.alpha <= 0) {
                    bear.state = BearState.IDLE
                    bear.stateTimer = Random.nextInt(100, 300)
                }
            }
        }
    }

    private fun moveAlongGrid(bear: Bear, targetIso: PointF): Boolean {
        // Step also scales with grid size to keep speed consistent relative to screen
        val step = 0.01f * (4.0f / gridSize) 
        
        if (abs(bear.isoPos.x - targetIso.x) > 0.005f) {
            val dx = if (targetIso.x > bear.isoPos.x) step else -step
            bear.isoPos.x += dx
            if (abs(bear.isoPos.x - targetIso.x) < step) bear.isoPos.x = targetIso.x
        } else if (abs(bear.isoPos.y - targetIso.y) > 0.005f) {
            val dy = if (targetIso.y > bear.isoPos.y) step else -step
            bear.isoPos.y += dy
            if (abs(bear.isoPos.y - targetIso.y) < step) bear.isoPos.y = targetIso.y
        } else {
            return true
        }

        // Update screen position from ISO
        val screen = toScreen(bear.isoPos.x, bear.isoPos.y)
        bear.lastDx = screen.x - bear.pos.x
        bear.lastDy = screen.y - bear.pos.y
        bear.pos.x = screen.x
        bear.pos.y = screen.y
        return false
    }

    private fun moveToward(bear: Bear, target: PointF): Boolean {
        val dx = target.x - bear.pos.x
        val dy = target.y - bear.pos.y
        val dist = hypot(dx, dy)
        if (dist <= BEAR_SPEED) {
            bear.pos.x = target.x
            bear.pos.y = target.y
            return true
        }
        val nx = dx / dist
        val ny = dy / dist
        bear.pos.x += nx * BEAR_SPEED
        bear.pos.y += ny * BEAR_SPEED
        bear.lastDx = nx
        bear.lastDy = ny
        return false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        
        drawIsometricGrid(canvas)

        val drawables = mutableListOf<Any>()
        drawables.addAll(slots)
        slots.forEach { slot -> 
            drawables.addAll(slot.bears.filter { it.state != BearState.IDLE })
        }
        
        drawables.sortBy { 
            when(it) {
                is IglooSlot -> it.center.y
                is Bear -> it.pos.y
                else -> 0f
            }
        }

        for (d in drawables) {
            when(d) {
                is IglooSlot -> drawIglooSlot(canvas, d)
                is Bear -> drawBear(canvas, d)
            }
        }
    }

    private fun drawIsometricGrid(canvas: Canvas) {
        val gridBound = gridSize * 0.5f
        val p1 = toScreen(0f, 0f)
        val p2 = toScreen(gridBound, 0f)
        val p3 = toScreen(gridBound, gridBound)
        val p4 = toScreen(0f, gridBound)
        
        val path = android.graphics.Path().apply {
            moveTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            lineTo(p3.x, p3.y)
            lineTo(p4.x, p4.y)
            close()
        }
        canvas.drawPath(path, gridFillPaint)
        canvas.drawPath(path, gridLinePaint)

        val steps = gridSize * 2
        for (i in 1 until steps) {
            val coord = i * 0.25f
            val startV = toScreen(coord, 0f)
            val endV = toScreen(coord, gridBound)
            canvas.drawLine(startV.x, startV.y, endV.x, endV.y, gridLinePaint)
            
            val startH = toScreen(0f, coord)
            val endH = toScreen(gridBound, coord)
            canvas.drawLine(startH.x, startH.y, endH.x, endH.y, gridLinePaint)
        }
    }

    private fun drawIglooSlot(canvas: Canvas, slot: IglooSlot) {
        val bmp = iglooBitmaps.getOrPut(slot.type.drawableRes) { decode(slot.type.drawableRes, dynamicIglooSize.toInt()) }
        val dst = slot.rect
        canvas.drawBitmap(bmp, null, dst, spritePaint)
    }

    private fun drawBear(canvas: Canvas, bear: Bear) {
        if (bear.alpha <= 0) return
        
        val moving = bear.state == BearState.ROAMING || bear.state == BearState.RETURNING
        val phase = (tickCount + bear.bobOffset) * 0.45f
        val bob = if (moving) (sin(phase.toDouble()) * BOB_AMPLITUDE).toFloat() else 0f
        val rot = if (moving) (sin(phase.toDouble()) * ROT_AMPLITUDE_DEG).toFloat() else 0f

        val dx = bear.lastDx
        val dy = bear.lastDy
        val (bmp, flipH) = when {
            !moving -> bearFront to false
            abs(dx) > abs(dy) -> bearLeft to (dx > 0f)
            dy < 0f -> bearBack to false
            else -> bearFront to false
        }

        val half = dynamicBearSize / 2f
        val left = bear.pos.x - half
        val top = bear.pos.y - half + bob
        val dst = RectF(left, top, left + dynamicBearSize, top + dynamicBearSize)

        spritePaint.alpha = bear.alpha
        canvas.save()
        canvas.rotate(rot, bear.pos.x, bear.pos.y + bob)
        if (flipH) {
            canvas.scale(-1f, 1f, bear.pos.x, bear.pos.y + bob)
        }
        canvas.drawBitmap(bmp, null, dst, spritePaint)
        canvas.restore()
        spritePaint.alpha = 255
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return super.onTouchEvent(event)
    }

    /** Called when a focus session completes. Refreshes affordability + UI. */
    fun onGoalCompleted() {
        updateDynamicScale(width, height)
        buildLayout(width, height)
        invalidate()
    }

    private fun decode(resId: Int, targetPx: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(resources, resId, bounds)
        val target = targetPx.coerceAtLeast(1)
        var sample = 1
        var halfW = bounds.outWidth / 2
        var halfH = bounds.outHeight / 2
        while (halfW >= target && halfH >= target) {
            sample *= 2
            halfW /= 2
            halfH /= 2
        }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = sample
        }
        return BitmapFactory.decodeResource(resources, resId, opts)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
