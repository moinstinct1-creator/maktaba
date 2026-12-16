package app.maktaba.reader.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/**
 * Where the lines are on a page: Waraqa's line finder, which is PaddleOCR's PP-OCRv5 detector
 * (Apache-2.0), run here on the phone.
 *
 * The detector answers with a map of "how much of this pixel is text", and a line is one connected
 * region of that map. Regions are found by rows of pixels rather than one pixel at a time: a page is
 * millions of pixels, and a per-pixel walk over them is the difference between a page that arrives
 * and one that does not. Each region is then grown a little, because the map stops at the letters'
 * edges and the model was trained on lines with air around them.
 */
internal class WaraqaFinder(
    private val session: OrtSession,
    private val environment: OrtEnvironment,
    private val inputName: String,
) {

    /** The lines of a page, in page pixels. */
    fun detect(gray: ByteArray, width: Int, height: Int): List<WaraqaLayout.Box> {
        if (width < 8 || height < 8) return emptyList()
        val ratio = if (maxOf(width, height) > LONG_SIDE) LONG_SIDE.toFloat() / maxOf(width, height) else 1f
        val scaledHeight = ((height * ratio).toInt() / 32 * 32).coerceAtLeast(32)
        val scaledWidth = ((width * ratio).toInt() / 32 * 32).coerceAtLeast(32)
        val input = FloatArray(3 * scaledHeight * scaledWidth)
        // The page as grey, laid out as the detector expects it: three channels, then the height,
        // then the width, each channel scaled the way the detector was trained.
        for (y in 0 until scaledHeight) {
            val sourceY = (y * height / scaledHeight).coerceIn(0, height - 1)
            for (x in 0 until scaledWidth) {
                val sourceX = (x * width / scaledWidth).coerceIn(0, width - 1)
                val value = (gray[sourceY * width + sourceX].toInt() and 0xFF) / 255f
                val at = y * scaledWidth + x
                input[at] = (value - MEAN_R) / STD_R
                input[scaledHeight * scaledWidth + at] = (value - MEAN_G) / STD_G
                input[2 * scaledHeight * scaledWidth + at] = (value - MEAN_B) / STD_B
            }
        }
        val probability = OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(input),
            longArrayOf(1, 3, scaledHeight.toLong(), scaledWidth.toLong()),
        )
        val map: Array<FloatArray>
        val mapWidth: Int
        val mapHeight: Int
        probability.use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val out = result[0].value
                @Suppress("UNCHECKED_CAST")
                val batch = out as Array<Array<Array<FloatArray>>>
                // [batch][channel][row][column]: one picture, one channel, then the page's own rows.
                val single = batch[0][0]
                mapHeight = single.size
                mapWidth = if (mapHeight > 0) single[0].size else 0
                map = single
            }
        }
        if (mapWidth <= 0 || mapHeight <= 0) return emptyList()
        return boxesOf(map, mapWidth, mapHeight, width, height)
    }

    /** Every region of the map that is text, grown by the margin the reader was trained with. */
    private fun boxesOf(
        map: Array<FloatArray>,
        mapWidth: Int,
        mapHeight: Int,
        width: Int,
        height: Int,
    ): List<WaraqaLayout.Box> {
        val label = IntArray(mapWidth * mapHeight)
        val parent = ArrayList<Int>()
        parent.add(-1)
        var next = 1
        fun root(of: Int): Int {
            var index = of
            while (parent[index] != index) {
                parent[index] = parent[parent[index]]
                index = parent[index]
            }
            return index
        }
        fun join(a: Int, b: Int) {
            val left = root(a)
            val right = root(b)
            if (left != right) parent[right] = left
        }
        // Row by row: each stretch of text pixels is one run, and a run belongs to the run it
        // touches in the row above — the same row, one to the left, or one to the right.
        val previous = ArrayList<IntArray>() // [start, end, label]
        for (y in 0 until mapHeight) {
            val row = map[y]
            val current = ArrayList<IntArray>()
            var x = 0
            while (x < mapWidth) {
                if (row[x] <= THRESHOLD) {
                    x++
                    continue
                }
                val start = x
                while (x < mapWidth && row[x] > THRESHOLD) x++
                val end = x
                var labelHere = 0
                for (run in previous) {
                    if (run[0] <= end && start <= run[1]) {
                        if (labelHere == 0) {
                            labelHere = root(run[2])
                        } else {
                            join(labelHere, run[2])
                        }
                    }
                }
                if (labelHere == 0) {
                    labelHere = next
                    parent.add(next)
                    next++
                }
                current.add(intArrayOf(start, end, labelHere))
            }
            for (run in current) {
                for (x2 in run[0] until run[1]) label[y * mapWidth + x2] = run[2]
            }
            previous.clear()
            previous.addAll(current)
        }
        // One pass over the pixels: each region's box and how much of it is text.
        val left = IntArray(next) { Int.MAX_VALUE }
        val top = IntArray(next) { Int.MAX_VALUE }
        val right = IntArray(next) { Int.MIN_VALUE }
        val bottom = IntArray(next) { Int.MIN_VALUE }
        val sum = FloatArray(next)
        val count = IntArray(next)
        for (y in 0 until mapHeight) {
            val row = map[y]
            for (x in 0 until mapWidth) {
                val at = y * mapWidth + x
                if (label[at] == 0) continue
                val id = root(label[at])
                if (x < left[id]) left[id] = x
                if (x > right[id]) right[id] = x
                if (y < top[id]) top[id] = y
                if (y > bottom[id]) bottom[id] = y
                sum[id] += row[x]
                count[id]++
            }
        }
        val scaleX = width.toFloat() / mapWidth
        val scaleY = height.toFloat() / mapHeight
        val boxes = ArrayList<WaraqaLayout.Box>()
        for (id in 1 until next) {
            if (count[id] == 0) continue
            val w = right[id] - left[id] + 1
            val h = bottom[id] - top[id] + 1
            if (w < 4 || h < 4) continue
            // How much of this region is text: the map's own answer, not its outline's.
            if (sum[id] / count[id] < SCORE) continue
            val grow = (w * h) * UNCLIP / (2f * (w + h)).coerceAtLeast(1f)
            val growY = minOf(grow, 0.4f * h)
            boxes.add(
                WaraqaLayout.Box(
                    left = ((left[id] - grow) * scaleX).coerceIn(0f, width.toFloat()),
                    top = ((top[id] - growY) * scaleY).coerceIn(0f, height.toFloat()),
                    right = ((right[id] + 1 + grow) * scaleX).coerceIn(0f, width.toFloat()),
                    bottom = ((bottom[id] + 1 + growY) * scaleY).coerceIn(0f, height.toFloat()),
                ),
            )
        }
        if (boxes.isEmpty()) return emptyList()
        // A page's own line height decides which boxes are lines: a speck of noise and a box that
        // swallowed two lines are both left out.
        val median = WaraqaLayout.median(boxes.map { it.height })
        return boxes.filter { it.height >= 0.4f * median && it.height <= 3.2f * median }
    }

    private companion object {
        const val LONG_SIDE = 960
        const val THRESHOLD = 0.3f
        const val SCORE = 0.5f
        const val UNCLIP = 1.5f
        const val MEAN_R = 0.485f
        const val MEAN_G = 0.456f
        const val MEAN_B = 0.406f
        const val STD_R = 0.229f
        const val STD_G = 0.224f
        const val STD_B = 0.225f
    }
}
