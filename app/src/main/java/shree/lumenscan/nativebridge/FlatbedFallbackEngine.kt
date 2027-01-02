package shree.lumenscan.nativebridge

import android.graphics.Bitmap
import android.graphics.Color
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.EdgeSide
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.NormPoint
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

//eng Compact lock-free edge field built once per source bitmap off the Main thread for <0.15ms drag snapping.
class EdgeSnapField(
    val width: Int,
    val height: Int,
    val luma: ShortArray,
    val chroma: ShortArray
)

//eng High-speed multi-threaded pure-Kotlin flatbed image processing engine used whenever native C++ .so is unavailable,
//eng and providing lock-free EdgeSnapField queries for smooth Crop drag gestures across all builds.
internal object FlatbedFallbackEngine {

    private val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    private val threadIndex = AtomicInteger(1)
    private val workerPool = Executors.newFixedThreadPool(workerCount) { runnable ->
        Thread(runnable, "lumenscan-flatbed-${threadIndex.getAndIncrement()}").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    private val snapFieldCache = Collections.synchronizedMap(WeakHashMap<Bitmap, EdgeSnapField>())

    fun buildEdgeSnapField(bitmap: Bitmap): EdgeSnapField? {
        if (bitmap.isRecycled || bitmap.width < 24 || bitmap.height < 24) return null
        snapFieldCache[bitmap]?.let { return it }

        val sw = bitmap.width
        val sh = bitmap.height
        val scale = min(1f, 280f / max(sw, sh))
        val w = max(24, (sw * scale).roundToInt())
        val h = max(24, (sh * scale).roundToInt())
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val luma = ShortArray(w * h)
        val chroma = ShortArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = ((r * 77 + g * 150 + b * 29) shr 8).toShort()
            chroma[i] = (max(r, max(g, b)) - min(r, min(g, b))).toShort()
        }
        return EdgeSnapField(w, h, luma, chroma).also { snapFieldCache[bitmap] = it }
    }

    //eng Lock-free <0.15ms directional paper-border snap & alignment evaluator operating directly on EdgeSnapField.
    fun snapFromField(
        field: EdgeSnapField,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int,
        edgeDirX: Float = 0f,
        edgeDirY: Float = 0f
    ): MagnetSnapResult {
        val w = field.width
        val h = field.height
        if (w < 24 || h < 24) return MagnetSnapResult(normX, normY, 0f, 0f)
        val luma = field.luma
        val chroma = field.chroma

        val cx = (normX * (w - 1)).roundToInt().coerceIn(2, w - 3)
        val cy = (normY * (h - 1)).roundToInt().coerceIn(2, h - 3)
        val radPx = max(4, (radiusNorm * min(w, h)).roundToInt().coerceIn(4, 22))

        val dirLen = hypot(edgeDirX, edgeDirY)
        val hasDir = dirLen > 1e-3f
        val nx = if (hasDir) -edgeDirY / dirLen else 0f
        val ny = if (hasDir) edgeDirX / dirLen else 0f

        fun borderScoreAt(x: Int, y: Int): Float {
            val idx = y * w + x
            val gx = abs(luma[idx + 1].toInt() - luma[idx - 1].toInt())
            val gy = abs(luma[idx + w].toInt() - luma[idx - w].toInt())
            val cxGrad = abs(chroma[idx + 1].toInt() - chroma[idx - 1].toInt())
            val cyGrad = abs(chroma[idx + w].toInt() - chroma[idx - w].toInt())

            val rawGrad = if (hasDir && handleType >= 4) {
                val dx = (nx * 2f).roundToInt().coerceIn(-2, 2)
                val dy = (ny * 2f).roundToInt().coerceIn(-2, 2)
                val pA = luma[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)].toInt()
                val pB = luma[(y - dy).coerceIn(0, h - 1) * w + (x - dx).coerceIn(0, w - 1)].toInt()
                abs(pA - pB) * 0.78f + max(gx, gy) * 0.25f
            } else {
                when (handleType) {
                    4, 6 -> gy * 0.9f + cyGrad * 0.25f
                    5, 7 -> gx * 0.9f + cxGrad * 0.25f
                    else -> (gx + gy) * 0.65f + (cxGrad + cyGrad) * 0.18f
                }
            }

            // Distinguish real paper-vs-table border from interior printed text inside white paper
            val step = max(3, min(w, h) / 60)
            var minSide = 255
            var maxSide = 0
            var sideDiff = 0
            if (handleType == 4 || handleType == 6) {
                val up = luma[max(0, y - step) * w + x].toInt()
                val dn = luma[min(h - 1, y + step) * w + x].toInt()
                minSide = min(up, dn); maxSide = max(up, dn); sideDiff = abs(up - dn)
            } else if (handleType == 5 || handleType == 7) {
                val lf = luma[y * w + max(0, x - step)].toInt()
                val rt = luma[y * w + min(w - 1, x + step)].toInt()
                minSide = min(lf, rt); maxSide = max(lf, rt); sideDiff = abs(lf - rt)
            } else {
                val up = luma[max(0, y - step) * w + x].toInt()
                val dn = luma[min(h - 1, y + step) * w + x].toInt()
                val lf = luma[y * w + max(0, x - step)].toInt()
                val rt = luma[y * w + min(w - 1, x + step)].toInt()
                minSide = min(min(up, dn), min(lf, rt))
                maxSide = max(max(up, dn), max(lf, rt))
                sideDiff = max(abs(up - dn), abs(lf - rt))
            }

            val contrastWeight = when {
                minSide > 182 && sideDiff < 16 -> 0.42f // inside bright paper
                maxSide > 132 && sideDiff >= 20 -> 1.16f // strong paper boundary
                else -> 0.95f
            }
            return rawGrad * contrastWeight
        }

        var bestScore = 0f
        var bestX = cx
        var bestY = cy
        val centerScore = borderScoreAt(cx, cy)

        val y0 = max(2, cy - radPx)
        val y1 = min(h - 3, cy + radPx)
        val x0 = max(2, cx - radPx)
        val x1 = min(w - 3, cx + radPx)
        for (y in y0..y1) {
            for (x in x0..x1) {
                val distPen = 1f - 0.18f * (hypot((x - cx).toFloat(), (y - cy).toFloat()) / max(1, radPx))
                val s = borderScoreAt(x, y) * distPen
                if (s > bestScore) {
                    bestScore = s
                    bestX = x
                    bestY = y
                }
            }
        }

        return MagnetSnapResult(
            x = (bestX.toFloat() / max(1, w - 1)).coerceIn(0f, 1f),
            y = (bestY.toFloat() / max(1, h - 1)).coerceIn(0f, 1f),
            confidence = (bestScore / 54f).coerceIn(0f, 1f),
            directAlignmentScore = (centerScore / 48f).coerceIn(0f, 1f)
        )
    }

    fun snapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int,
        edgeDirX: Float = 0f,
        edgeDirY: Float = 0f
    ): MagnetSnapResult {
        val field = buildEdgeSnapField(bitmap) ?: return MagnetSnapResult(normX, normY, 0f, 0f)
        return snapFromField(field, normX, normY, radiusNorm, handleType, edgeDirX, edgeDirY)
    }

    // --- Normal Curve Edge + Monotone PCHIP Evaluator (matching C++ Coons surface behavior) ---

    // All image warping, deskew, illumination leveling, filtering, and sharpening live in
    // shree.lumenscan.engine.{DocGeometry, DocAlignment, DocFilterPipeline, DocProcessingEngine}.

    fun detectEdges(bitmap: Bitmap, neuralMask: NeuralMaskResult? = null): EdgeMesh {
        if (bitmap.isRecycled) return EdgeMesh.default8Point()
        val sw = bitmap.width
        val sh = bitmap.height
        if (sw < 40 || sh < 40) return EdgeMesh.default8Point()

        val scale = min(1f, 200f / max(sw, sh))
        val w = max(32, (sw * scale).roundToInt())
        val h = max(32, (sh * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val score = FloatArray(w * h)
        val hasMask = neuralMask != null && neuralMask.mask.size == neuralMask.width * neuralMask.height && neuralMask.width > 0
        for (y in 0 until h) {
            val row = y * w
            val my = if (hasMask) ((y.toFloat() / max(1, h - 1)) * (neuralMask!!.height - 1)).roundToInt().coerceIn(0, neuralMask.height - 1) else 0
            for (x in 0 until w) {
                val c = pixels[row + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) shr 8
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                val paperLike = (luma - chroma * 0.45f).coerceIn(0f, 255f)
                score[row + x] = if (hasMask) {
                    val mx = ((x.toFloat() / max(1, w - 1)) * (neuralMask!!.width - 1)).roundToInt().coerceIn(0, neuralMask.width - 1)
                    val prob = neuralMask.mask[my * neuralMask.width + mx].coerceIn(0f, 1f)
                    paperLike * 0.50f + prob * 255f * 0.50f
                } else {
                    paperLike
                }
            }
        }

        // Compare outer frame border vs center to separate sheet from background desk
        var borderSum = 0f
        var borderCnt = 0
        for (x in 0 until w) {
            borderSum += score[x] + score[(h - 1) * w + x]
            borderCnt += 2
        }
        for (y in 0 until h) {
            borderSum += score[y * w] + score[y * w + (w - 1)]
            borderCnt += 2
        }
        var centerSum = 0f
        var centerCnt = 0
        for (y in h / 4 until (h * 3) / 4) {
            val row = y * w
            for (x in w / 4 until (w * 3) / 4) {
                centerSum += score[row + x]
                centerCnt++
            }
        }
        val borderMean = borderSum / max(1, borderCnt)
        val centerMean = centerSum / max(1, centerCnt)
        if (!hasMask && centerMean - borderMean < 14f) {
            return EdgeMesh.default8Point()
        }
        val thresh = if (hasMask) {
            max(105f, borderMean + (centerMean - borderMean) * 0.42f)
        } else {
            borderMean + (centerMean - borderMean) * 0.45f
        }

        val mask = BooleanArray(w * h) { score[it] >= thresh }
        // Find extreme diagonal sums (TL = min x+y, TR = max x-y, BR = max x+y, BL = min x-y) on clean interior-connected foreground
        // Require solid 8-neighbor density (>=5) so stray bright table specks cannot hijack paper corners
        val minSumPts = IntArray(4); val minSumVals = IntArray(4) { Int.MAX_VALUE }
        val maxSumPts = IntArray(4); val maxSumVals = IntArray(4) { Int.MIN_VALUE }
        val maxDiffPts = IntArray(4); val maxDiffVals = IntArray(4) { Int.MIN_VALUE }
        val minDiffPts = IntArray(4); val minDiffVals = IntArray(4) { Int.MAX_VALUE }
        var fgCount = 0

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                var nbrs = 0
                if (mask[i - 1]) nbrs++
                if (mask[i + 1]) nbrs++
                if (mask[i - w]) nbrs++
                if (mask[i + w]) nbrs++
                if (mask[i - w - 1]) nbrs++
                if (mask[i - w + 1]) nbrs++
                if (mask[i + w - 1]) nbrs++
                if (mask[i + w + 1]) nbrs++
                if (nbrs < 5) continue

                fgCount++
                val s = x + y
                val d = x - y
                if (s < minSumVals[3]) {
                    var pos = 3
                    while (pos > 0 && s < minSumVals[pos - 1]) {
                        minSumVals[pos] = minSumVals[pos - 1]
                        minSumPts[pos] = minSumPts[pos - 1]
                        pos--
                    }
                    minSumVals[pos] = s; minSumPts[pos] = i
                }
                if (s > maxSumVals[3]) {
                    var pos = 3
                    while (pos > 0 && s > maxSumVals[pos - 1]) {
                        maxSumVals[pos] = maxSumVals[pos - 1]
                        maxSumPts[pos] = maxSumPts[pos - 1]
                        pos--
                    }
                    maxSumVals[pos] = s; maxSumPts[pos] = i
                }
                if (d > maxDiffVals[3]) {
                    var pos = 3
                    while (pos > 0 && d > maxDiffVals[pos - 1]) {
                        maxDiffVals[pos] = maxDiffVals[pos - 1]
                        maxDiffPts[pos] = maxDiffPts[pos - 1]
                        pos--
                    }
                    maxDiffVals[pos] = d; maxDiffPts[pos] = i
                }
                if (d < minDiffVals[3]) {
                    var pos = 3
                    while (pos > 0 && d < minDiffVals[pos - 1]) {
                        minDiffVals[pos] = minDiffVals[pos - 1]
                        minDiffPts[pos] = minDiffPts[pos - 1]
                        pos--
                    }
                    minDiffVals[pos] = d; minDiffPts[pos] = i
                }
            }
        }
        val pick = if (fgCount > 24) 2 else 0
        val minSum = minSumVals[pick]
        val maxSum = maxSumVals[pick]
        val maxDiff = maxDiffVals[pick]
        val minDiff = minDiffVals[pick]
        val coverage = fgCount.toFloat() / max(1, w * h)
        if (coverage < 0.14f || coverage > 0.96f || minSum == Int.MAX_VALUE || maxSum == Int.MIN_VALUE || maxDiff == Int.MIN_VALUE || minDiff == Int.MIN_VALUE) {
            return EdgeMesh.default8Point()
        }
        val tlX = minSumPts[pick] % w; val tlY = minSumPts[pick] / w
        val brX = maxSumPts[pick] % w; val brY = maxSumPts[pick] / w
        val trX = maxDiffPts[pick] % w; val trY = maxDiffPts[pick] / w
        val blX = minDiffPts[pick] % w; val blY = minDiffPts[pick] / w

        val nTl = NormPoint(x = (tlX.toFloat() / (w - 1)).coerceIn(0.008f, 0.45f), y = (tlY.toFloat() / (h - 1)).coerceIn(0.008f, 0.45f))
        val nTr = NormPoint(x = (trX.toFloat() / (w - 1)).coerceIn(0.55f, 0.992f), y = (trY.toFloat() / (h - 1)).coerceIn(0.008f, 0.45f))
        val nBr = NormPoint(x = (brX.toFloat() / (w - 1)).coerceIn(0.55f, 0.992f), y = (brY.toFloat() / (h - 1)).coerceIn(0.55f, 0.992f))
        val nBl = NormPoint(x = (blX.toFloat() / (w - 1)).coerceIn(0.008f, 0.45f), y = (blY.toFloat() / (h - 1)).coerceIn(0.55f, 0.992f))

        // Verify valid non-degenerate quad area (>= 14% of frame)
        val quadArea = 0.5f * abs(
            (nTl.x * nTr.y - nTr.x * nTl.y) +
                (nTr.x * nBr.y - nBr.x * nTr.y) +
                (nBr.x * nBl.y - nBl.x * nBr.y) +
                (nBl.x * nTl.y - nTl.x * nBl.y)
        )
        if (quadArea < 0.14f) return EdgeMesh.default8Point()

        val corners = listOf(nTl, nTr, nBr, nBl)
        val seed = EdgeMesh(corners = corners)
        return traceEdgeCurvesKeepingCorners(bitmap, seed, includeStraightMidpoints = false)
    }

    //eng Traces intermediate side knots between LOCKED 4 corners on a compact luma field (pure-Kotlin Step 2 AI).
    fun traceEdgeCurvesKeepingCorners(
        bitmap: Bitmap,
        lockedMesh: EdgeMesh,
        includeStraightMidpoints: Boolean = true
    ): EdgeMesh {
        if (lockedMesh.corners.size != 4) return lockedMesh
        val field = buildEdgeSnapField(bitmap) ?: return lockedMesh
        val corners = lockedMesh.corners

        fun traceSide(a: NormPoint, b: NormPoint, side: EdgeSide): List<NormPoint> {
            val vx = b.x - a.x
            val vy = b.y - a.y
            val len = hypot(vx, vy)
            if (len < 0.08f) return emptyList()
            val nx = -vy / len
            val ny = vx / len

            val traced = ArrayList<NormPoint>(3)
            var maxPerpDev = 0f
            var posCount = 0
            var negCount = 0
            for (k in listOf(0.25f, 0.50f, 0.75f)) {
                val bx = a.x + vx * k
                val by = a.y + vy * k
                var bestOffset = 0f
                var bestGrad = 0f
                for (step in -4..4) {
                    val off = step * 0.0050f
                    val px = ((bx + nx * off) * (field.width - 1)).roundToInt().coerceIn(2, field.width - 3)
                    val py = ((by + ny * off) * (field.height - 1)).roundToInt().coerceIn(2, field.height - 3)
                    val dx = (nx * 2f).roundToInt().coerceIn(-2, 2)
                    val dy = (ny * 2f).roundToInt().coerceIn(-2, 2)
                    val lA = field.luma[(py + dy).coerceIn(0, field.height - 1) * field.width + (px + dx).coerceIn(0, field.width - 1)].toInt()
                    val lB = field.luma[(py - dy).coerceIn(0, field.height - 1) * field.width + (px - dx).coerceIn(0, field.width - 1)].toInt()
                    // Regularize against deviating off the straight chord so printed borders don't bow flat pages.
                    val grad = abs(lA - lB).toFloat() * (1f - 0.30f * abs(step) / 4f)
                    if (grad > bestGrad) {
                        bestGrad = grad
                        bestOffset = off
                    }
                }
                if (bestGrad >= 28f && abs(bestOffset) >= 0.012f) {
                    if (bestOffset > 0f) posCount++ else negCount++
                    maxPerpDev = max(maxPerpDev, abs(bestOffset))
                    traced.add(
                        NormPoint(
                            x = (bx + nx * bestOffset).coerceIn(-0.10f, 1.10f),
                            y = (by + ny * bestOffset).coerceIn(-0.10f, 1.10f)
                        )
                    )
                }
            }
            val consistentBow = (posCount == 0 || negCount == 0) && traced.size >= 2
            return if (consistentBow && maxPerpDev >= 0.0125f) {
                traced
            } else {
                emptyList()
            }
        }

        return EdgeMesh(
            corners = corners,
            topPoints = traceSide(corners[0], corners[1], EdgeSide.TOP),
            rightPoints = traceSide(corners[1], corners[2], EdgeSide.RIGHT),
            bottomPoints = traceSide(corners[2], corners[3], EdgeSide.BOTTOM),
            leftPoints = traceSide(corners[3], corners[0], EdgeSide.LEFT)
        )
    }

    //eng Finds the highest-deviation or longest edge sub-segment to insert an AI edge knot when user taps (+).
    fun findBestNextEdgePoint(bitmap: Bitmap, mesh: EdgeMesh): Pair<EdgeMesh, Pair<EdgeSide, String>>? {
        if (mesh.corners.size != 4) return null
        val field = buildEdgeSnapField(bitmap)
        val c = mesh.corners
        val sideDefs = listOf(
            Triple(EdgeSide.TOP, c[0], c[1]),
            Triple(EdgeSide.RIGHT, c[1], c[2]),
            Triple(EdgeSide.BOTTOM, c[2], c[3]),
            Triple(EdgeSide.LEFT, c[3], c[0])
        )

        var bestSide = EdgeSide.TOP
        var bestInsertIdx = 0
        var bestScore = -1f
        var bestPt = NormPoint(x = (c[0].x + c[1].x) * 0.5f, y = (c[0].y + c[1].y) * 0.5f)

        for ((side, startC, endC) in sideDefs) {
            val pts = mesh.pointsForSide(side)
            val full = listOf(startC) + pts + listOf(endC)
            for (i in 0 until full.lastIndex) {
                val p0 = full[i]
                val p1 = full[i + 1]
                val segLen = hypot(p1.x - p0.x, p1.y - p0.y)
                if (segLen < 0.05f) continue
                val midX = (p0.x + p1.x) * 0.5f
                val midY = (p0.y + p1.y) * 0.5f
                val snap = if (field != null) {
                    val hType = when (side) {
                        EdgeSide.TOP -> 4
                        EdgeSide.RIGHT -> 5
                        EdgeSide.BOTTOM -> 6
                        EdgeSide.LEFT -> 7
                    }
                    snapFromField(field, midX, midY, 0.045f, hType, p1.x - p0.x, p1.y - p0.y)
                } else {
                    MagnetSnapResult(midX, midY, 0f, 0f)
                }
                val dev = hypot(snap.x - midX, snap.y - midY)
                val score = segLen * 0.55f + (if (snap.snapped) dev * 2.5f else 0f)
                if (score > bestScore) {
                    bestScore = score
                    bestSide = side
                    bestInsertIdx = i
                    bestPt = if (snap.snapped) {
                        NormPoint(x = snap.x.coerceIn(0.008f, 0.992f), y = snap.y.coerceIn(0.008f, 0.992f))
                    } else {
                        NormPoint(x = midX.coerceIn(0.008f, 0.992f), y = midY.coerceIn(0.008f, 0.992f))
                    }
                }
            }
        }

        val updated = mesh.pointsForSide(bestSide).toMutableList()
        updated.add(bestInsertIdx.coerceIn(0, updated.size), bestPt)
        return mesh.updateSide(bestSide, updated) to (bestSide to bestPt.id)
    }

    fun analyzeDocumentVisuals(bitmap: Bitmap): DocumentVisualAnalysis {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        }
        val field = buildEdgeSnapField(bitmap)
            ?: return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        var brightPaper = 0
        var colorInk = 0
        val total = field.luma.size
        for (i in 0 until total) {
            val luma = field.luma[i].toInt()
            val chroma = field.chroma[i].toInt()
            if (luma >= 188 && chroma <= 32) brightPaper++
            if (chroma >= 38 && luma in 35..225) colorInk++
        }
        val denom = max(1, total).toFloat()
        val whiteRatio = (brightPaper / denom).coerceIn(0f, 1f)
        val colorRatio = (colorInk / denom).coerceIn(0f, 1f)
        val (docClass, recFilter) = when {
            whiteRatio < 0.30f && colorRatio > 0.22f -> 2 to FilterMode.MAGIC
            colorRatio >= 0.015f -> 1 to FilterMode.PRINTER
            whiteRatio < 0.45f -> 3 to FilterMode.PRINTER
            else -> 0 to FilterMode.PRINTER
        }
        return DocumentVisualAnalysis(docClass, recFilter, whiteRatio, colorRatio, emptyList(), emptyList())
    }

    fun assessFrameQuality(bitmap: Bitmap): FrameQualityMetrics {
        if (bitmap.isRecycled || bitmap.width < 24 || bitmap.height < 24) {
            return FrameQualityMetrics(0.45f, 0.12f, 0.60f, 0f, 0.50f)
        }
        val scale = min(1f, 128f / max(bitmap.width, bitmap.height))
        val w = max(24, (bitmap.width * scale).roundToInt())
        val h = max(24, (bitmap.height * scale).roundToInt())
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val luma = IntArray(w * h)
        var sum = 0L
        var glare = 0
        for (i in pixels.indices) {
            val c = pixels[i]
            val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
            luma[i] = l
            sum += l
            if (l >= 250) glare++
        }
        val mean = sum.toFloat() / pixels.size
        var varSum = 0.0
        for (l in luma) {
            val d = l - mean
            varSum += d * d
        }
        val std = sqrt(varSum / pixels.size).toFloat()

        var lapSum = 0L
        var lapCnt = 0
        var noiseSum = 0L
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val lap = abs(4 * luma[row + x] - luma[row + x - 1] - luma[row + x + 1] - luma[row - w + x] - luma[row + w + x])
                lapSum += lap
                if (lap < 18) noiseSum += lap
                lapCnt++
            }
        }
        val denom = max(1, lapCnt).toFloat()
        return FrameQualityMetrics(
            sharpness = ((lapSum / denom) / 26f).coerceIn(0f, 1f),
            noiseScore = ((noiseSum / denom) / 8f).coerceIn(0f, 1f),
            brightness = (mean / 255f).coerceIn(0f, 1f),
            glareFraction = (glare.toFloat() / pixels.size).coerceIn(0f, 1f),
            contrast = (std / 76f).coerceIn(0f, 1f)
        )
    }


}
