package shree.lumenscan.engine

import android.graphics.Bitmap
import android.graphics.Color
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.EdgeMesh
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI

/** Lightweight bounded parallel row splitter shared by the rebuilt document engine. */
internal object DocParallel {
    fun forRows(height: Int, block: (startY: Int, endY: Int) -> Unit) {
        if (height < 220) {
            block(0, height)
            return
        }
        val threads = min(4, max(2, Runtime.getRuntime().availableProcessors() / 2))
        val chunk = (height + threads - 1) / threads
        val workers = ArrayList<Thread>(threads - 1)
        for (t in 1 until threads) {
            val s = t * chunk
            if (s >= height) break
            val e = min(height, s + chunk)
            workers.add(Thread { block(s, e) }.apply { start() })
        }
        block(0, min(height, chunk))
        for (w in workers) w.join()
    }
}

/**
 * Clean, rebuilt-from-scratch Kotlin document processing engine.
 *
 * Replaces the stacked legacy deskew/dewarp/double-sharpen chain with a single predictable pipeline:
 * 1. Exact 4-corner homography + 3D metric aspect sizing (zero silent drift or squish).
 * 2. Optional ultra-conservative micro-deskew (±2.5° max, dual-half + vertical-border verified).
 * 3. Single-pass anti-ringing Catmull-Rom bicubic warp matching Split-View Original pixel-for-pixel.
 * 4. Luminance-anchored illumination leveling & zero-glitter noise-cored unsharp polish.
 */
internal object DocProcessingEngine {

    fun warpAndFilter(
        source: Bitmap,
        mesh: EdgeMesh,
        filterCode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        maxOutputDim: Int,
        flatbedDewarp: Boolean = true,
        dewarpMode: DewarpMode = DewarpMode.AUTO,
        manualSkewDeg: Float = 0f
    ): Bitmap {
        if (source.isRecycled) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val sw = source.width
        val sh = source.height
        if (sw < 16 || sh < 16) return source.copy(Bitmap.Config.ARGB_8888, false)

        val corners = if (mesh.corners.size == 4) mesh.corners else EdgeMesh.default8Point().corners
        val (outW, outH) = DocGeometry.estimateMetricOutputSize(
            tl = corners[0], tr = corners[1], br = corners[2], bl = corners[3],
            srcWidth = sw.toFloat(), srcHeight = sh.toFloat(),
            maxOutputDim = maxOutputDim.coerceIn(160, 3000)
        )

        val srcPixels = IntArray(sw * sh)
        source.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

        val h = DocGeometry.computeUnitSquareHomography(corners)
        val curves = DocGeometry.buildMeshCurves(mesh)
        val anyCurve = curves.any { it.active }

        // Build compact low-res preview strictly for safe micro-deskew verification
        val autoAlignEnabled = flatbedDewarp && dewarpMode != DewarpMode.PLANAR
        val alignment = if (h != null && filterCode != 0 && (autoAlignEnabled || abs(manualSkewDeg) >= 0.05f)) {
            if (abs(manualSkewDeg) >= 0.05f) {
                DocAlignment.resolveDeskew(null, 0, 0, filterCode, autoAlignEnabled, manualSkewDeg)
            } else {
                val pw = 280
                val ph = max(140, ((280f * outH) / max(1, outW)).roundToInt())
                val preview = IntArray(pw * ph)
                val pInvW = 1.0 / max(1, pw - 1)
                val pInvH = 1.0 / max(1, ph - 1)
                for (py in 0 until ph) {
                    val v = py * pInvH
                    val row = py * pw
                    for (px in 0 until pw) {
                        val u = px * pInvW
                        val (mx, my) = DocGeometry.applyHomography(h, u, v)
                        preview[row + px] = DocGeometry.sampleBilinear(srcPixels, sw, sh, mx * (sw - 1), my * (sh - 1))
                    }
                }
                DocAlignment.resolveDeskew(preview, pw, ph, filterCode, autoAlignEnabled, 0f)
            }
        } else {
            DocAlignment.AlignmentResult.IDENTITY
        }

        val dstPixels = IntArray(outW * outH)
        val swMax = (sw - 1).toFloat()
        val shMax = (sh - 1).toFloat()
        val invW = 1f / max(1, outW - 1)
        val invH = 1f / max(1, outH - 1)
        val aspect = outW.toFloat() / max(1, outH)

        val applyRot = alignment.active
        val rad = -alignment.deskewDeg * PI.toFloat() / 180f
        val cosA = cos(rad)
        val sinA = sin(rad)
        val invFit = if (applyRot) DocAlignment.computeFitScale(alignment.deskewDeg, aspect) else 1f

        val tl = corners[0]; val tr = corners[1]; val br = corners[2]; val bl = corners[3]

        DocParallel.forRows(outH) { yStart, yEnd ->
            for (y in yStart until yEnd) {
                val rawV = y * invH
                val rowOff = y * outW
                for (x in 0 until outW) {
                    val rawU = x * invW
                    val uF: Float
                    val vF: Float
                    if (applyRot) {
                        val dx = (rawU - 0.5f) * aspect
                        val dy = rawV - 0.5f
                        uF = (dx * cosA - dy * sinA) * invFit / aspect + 0.5f
                        vF = (dx * sinA + dy * cosA) * invFit + 0.5f
                        if (uF < 0f || uF > 1f || vF < 0f || vF > 1f) {
                            dstPixels[rowOff + x] = Color.WHITE
                            continue
                        }
                    } else {
                        uF = rawU
                        vF = rawV
                    }

                    var mx: Float
                    var my: Float
                    if (h != null) {
                        val mapped = DocGeometry.applyHomography(h, uF.toDouble(), vF.toDouble())
                        mx = mapped.first
                        my = mapped.second
                        if (anyCurve) {
                            val sxU = uF * uF * (3f - 2f * uF)
                            val syV = vF * vF * (3f - 2f * vF)
                            if (curves[0].active) {
                                val edge = DocGeometry.applyHomography(h, uF.toDouble(), 0.0)
                                val d = DocGeometry.evalNormalEdgeDelta(curves[0], edge.first, edge.second)
                                mx += (1f - syV) * d.first
                                my += (1f - syV) * d.second
                            }
                            if (curves[2].active) {
                                val edge = DocGeometry.applyHomography(h, uF.toDouble(), 1.0)
                                val d = DocGeometry.evalNormalEdgeDelta(curves[2], edge.first, edge.second)
                                mx += syV * d.first
                                my += syV * d.second
                            }
                            if (curves[3].active) {
                                val edge = DocGeometry.applyHomography(h, 0.0, vF.toDouble())
                                val d = DocGeometry.evalNormalEdgeDelta(curves[3], edge.first, edge.second)
                                mx += (1f - sxU) * d.first
                                my += (1f - sxU) * d.second
                            }
                            if (curves[1].active) {
                                val edge = DocGeometry.applyHomography(h, 1.0, vF.toDouble())
                                val d = DocGeometry.evalNormalEdgeDelta(curves[1], edge.first, edge.second)
                                mx += sxU * d.first
                                my += sxU * d.second
                            }
                        }
                    } else {
                        mx = (1f - uF) * (1f - vF) * tl.x + uF * (1f - vF) * tr.x +
                            uF * vF * br.x + (1f - uF) * vF * bl.x
                        my = (1f - uF) * (1f - vF) * tl.y + uF * (1f - vF) * tr.y +
                            uF * vF * br.y + (1f - uF) * vF * bl.y
                    }

                    if (mx < 0.001f || mx > 0.999f || my < 0.001f || my > 0.999f) {
                        dstPixels[rowOff + x] = Color.WHITE
                    } else {
                        dstPixels[rowOff + x] = DocGeometry.sampleBicubicAntiRing(
                            srcPixels, sw, sh, mx * swMax, my * shMax
                        )
                    }
                }
            }
        }

        DocFilterPipeline.apply(
            pixels = dstPixels,
            width = outW,
            height = outH,
            filterCode = filterCode,
            brightness = brightness,
            contrast = contrast,
            sharpness = sharpness
        )

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPixels, 0, outW, 0, 0, outW, outH)
        return out
    }

    /** Gentle noise-cored sharpening for pre-cropped bitmaps (zero glitter halos). */
    fun enhanceCapturedBitmap(source: Bitmap, sharpness: Float = 24f): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return source.copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val sigma = DocFilterPipeline.estimateNoiseSigma(pixels, w, h)
        if (sigma >= 2.0f) {
            DocFilterPipeline.denoiseFlatPaperOnly(pixels, w, h, sigma)
        }
        val normSharp = (sharpness / 100f).coerceIn(0f, 1f)
        DocFilterPipeline.applyGentleUnsharpMask(
            pixels = pixels,
            w = w,
            h = h,
            amount = 0.08f + normSharp * 0.26f,
            coring = max(3.8f, sigma * 1.45f),
            maxBrightHalo = 6f,
            maxDarkBoost = 16f
        )
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
