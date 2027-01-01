package com.lhacenmed.sona.core.designsystem.component.cover

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import com.lhacenmed.sona.core.model.CollageLayout

/** The gap between a grid's covers, as a share of the composition's side. */
private const val GRID_GAP_RATIO = ComposeCoverDefaults.GAP_RATIO / 2

/** The side of a slanted wall's covers and the gap between them, as shares of the composition's side, and the wall's slant. */
private const val SLANTED_COVER_RATIO = 0.44f
private const val SLANTED_GAP_RATIO = 0.05f
private const val SLANT_DEGREES = 24f

/** How many covers from its middle a slanted wall goes on each way: past every corner, turned as it is. */
private const val SLANTED_REACH = 2

/** The covers in even rows - three of three, or two of two with fewer than nine - each with corners of its own. */
internal fun composeGrid(bitmaps: List<Bitmap>, size: Int, cornerRadiusRatio: Float): Bitmap {
    val perRow = if (bitmaps.size < CollageLayout.GRID.coverCount) 2 else 3
    val gap = size * GRID_GAP_RATIO
    val side = (size - gap * (perRow - 1)) / perRow
    val result = createBitmap(size, size)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    repeat(perRow * perRow) { index ->
        val left = index % perRow * (side + gap)
        val top = index / perRow * (side + gap)
        drawRoundedCover(canvas, bitmaps[index], RectF(left, top, left + side, top + side), side * cornerRadiusRatio, paint)
    }
    return result
}

/** The covers over and over in columns set half a cover apart, the whole wall turned on a slant and running off every edge. */
internal fun composeSlanted(bitmaps: List<Bitmap>, size: Int, cornerRadiusRatio: Float): Bitmap {
    val side = size * SLANTED_COVER_RATIO
    val step = side + size * SLANTED_GAP_RATIO
    val middle = size / 2f
    val result = createBitmap(size, size)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    Canvas(result).withRotation(SLANT_DEGREES, middle, middle) {
        for (column in -SLANTED_REACH..SLANTED_REACH) {
            for (row in -SLANTED_REACH..SLANTED_REACH) {
                val left = middle - side / 2 + column * step
                val top = middle - side / 2 + (row + if (column % 2 == 0) 0f else 0.5f) * step
                // Apart by different counts across and down, so no cover ever lies beside itself.
                val bitmap = bitmaps[(column * 2 + row * 3).mod(bitmaps.size)]
                drawRoundedCover(this, bitmap, RectF(left, top, left + side, top + side), side * cornerRadiusRatio, paint)
            }
        }
    }
    return result
}

private fun drawRoundedCover(canvas: Canvas, bitmap: Bitmap, rect: RectF, cornerRadius: Float, paint: Paint) {
    val savedLayer = canvas.saveLayer(rect, null)
    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)
    paint.xfermode = SourceInXfermode
    drawBitmapCover(canvas, bitmap, rect, paint)
    paint.xfermode = null
    canvas.restoreToCount(savedLayer)
}
