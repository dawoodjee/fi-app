package com.fi.shared

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level L, versions 1..6, up to 134 UTF-8 bytes)
 * rendering a crisp inline SVG with zero external JS dependencies.
 */
object QrSvg {
    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val totalDataCodewords: Int,
        val eccCodewordsPerBlock: Int,
        val numBlocks: Int,
        val alignCenters: IntArray
    )

    private val SPECS = arrayOf(
        VersionSpec(1, 21, 19, 7, 1, intArrayOf()),
        VersionSpec(2, 25, 34, 10, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 55, 15, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 80, 20, 1, intArrayOf(6, 26)),
        VersionSpec(5, 37, 108, 26, 1, intArrayOf(6, 30)),
        VersionSpec(6, 41, 136, 18, 2, intArrayOf(6, 34))
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) GF_EXP[i] = GF_EXP[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsGenerator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, eccLen: Int): IntArray {
        val gen = rsGenerator(eccLen)
        val res = IntArray(eccLen)
        for (b in data) {
            val factor = b xor res[0]
            for (i in 0 until eccLen - 1) res[i] = res[i + 1]
            res[eccLen - 1] = 0
            for (i in 0 until eccLen) res[i] = res[i] xor gfMul(gen[i + 1], factor)
        }
        return res
    }

    fun encodeToSvg(text: String, pixelSize: Int = 180, marginModules: Int = 3): String {
        val bytes = text.encodeToByteArray()
        val spec = SPECS.firstOrNull { bytes.size + 2 <= it.totalDataCodewords }
            ?: return ""

        val dataCodewords = buildDataCodewords(bytes, spec.totalDataCodewords)
        val allCodewords = interleaveWithEcc(dataCodewords, spec)

        val n = spec.size
        val baseModules = Array(n) { BooleanArray(n) }
        val isFunc = Array(n) { BooleanArray(n) }

        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until n && y in 0 until n) {
                baseModules[y][x] = dark
                isFunc[y][x] = true
            }
        }

        // Finder patterns + separators
        val finders = arrayOf(0 to 0, (n - 7) to 0, 0 to (n - 7))
        for ((fx, fy) in finders) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val dark = dx in 0..6 && dy in 0..6 && (
                        dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                            (dx in 2..4 && dy in 2..4)
                        )
                    setFunc(fx + dx, fy + dy, dark)
                }
            }
        }

        // Timing patterns
        for (i in 8 until n - 8) {
            setFunc(i, 6, i % 2 == 0)
            setFunc(6, i, i % 2 == 0)
        }

        // Alignment patterns (versions 2..6)
        for (cy in spec.alignCenters) {
            for (cx in spec.alignCenters) {
                if ((cx == 6 && cy == 6) || (cx == 6 && cy == n - 7) || (cx == n - 7 && cy == 6)) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFunc(cx + dx, cy + dy, d != 1)
                    }
                }
            }
        }

        // Dark module
        setFunc(8, 4 * spec.version + 9, true)

        // Reserve format info cells
        for (i in 0..8) {
            if (!isFunc[8][i]) setFunc(i, 8, false)
            if (!isFunc[i][8]) setFunc(8, i, false)
        }
        for (i in 0..7) {
            setFunc(n - 1 - i, 8, false)
            if (i < 7) setFunc(8, n - 1 - i, false)
        }

        // Place data bits in zigzag columns
        var bitIdx = 0
        val totalBits = allCodewords.size * 8
        var right = n - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until n) {
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) n - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    if (!isFunc[y][x]) {
                        val dark = if (bitIdx < totalBits) {
                            ((allCodewords[bitIdx ushr 3] ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else false
                        baseModules[y][x] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
        }

        // Choose mask with lowest penalty (mask 0..7)
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestGrid = baseModules
        for (mask in 0..7) {
            val grid = Array(n) { y ->
                BooleanArray(n) { x ->
                    if (isFunc[y][x]) baseModules[y][x]
                    else baseModules[y][x] xor maskCondition(mask, x, y)
                }
            }
            writeFormatBits(grid, mask)
            val p = penaltyScore(grid)
            if (p < bestPenalty) {
                bestPenalty = p
                bestMask = mask
                bestGrid = grid
            }
        }
        writeFormatBits(bestGrid, bestMask)

        val totalModules = n + marginModules * 2
        val sb = StringBuilder()
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="$pixelSize" height="$pixelSize" viewBox="0 0 $totalModules $totalModules" shape-rendering="crispEdges">""")
        sb.append("""<rect width="$totalModules" height="$totalModules" fill="#FFFFFF"/>""")
        sb.append("""<path d="""")
        for (y in 0 until n) {
            for (x in 0 until n) {
                if (bestGrid[y][x]) {
                    sb.append("M").append(x + marginModules).append(",").append(y + marginModules).append("h1v1h-1z")
                }
            }
        }
        sb.append("""" fill="#111113"/></svg>""")
        return sb.toString()
    }

    private fun buildDataCodewords(bytes: ByteArray, capacity: Int): IntArray {
        val bits = ArrayList<Int>(capacity * 8)
        fun push(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        push(0b0100, 4) // Byte mode
        push(bytes.size, 8) // Byte count (versions 1..9)
        for (b in bytes) push(b.toInt() and 0xFF, 8)
        val capBits = capacity * 8
        repeat(minOf(4, capBits - bits.size)) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        val out = IntArray(capacity)
        var idx = 0
        while (idx * 8 < bits.size && idx < capacity) {
            var v = 0
            for (j in 0..7) v = (v shl 1) or bits[idx * 8 + j]
            out[idx] = v
            idx++
        }
        var pad = 0xEC
        while (idx < capacity) {
            out[idx++] = pad
            pad = if (pad == 0xEC) 0x11 else 0xEC
        }
        return out
    }

    private fun interleaveWithEcc(data: IntArray, spec: VersionSpec): IntArray {
        val blocks = spec.numBlocks
        val blockSize = spec.totalDataCodewords / blocks
        val dataBlocks = Array(blocks) { b -> data.copyOfRange(b * blockSize, (b + 1) * blockSize) }
        val eccBlocks = Array(blocks) { b -> rsRemainder(dataBlocks[b], spec.eccCodewordsPerBlock) }

        val out = IntArray(spec.totalDataCodewords + blocks * spec.eccCodewordsPerBlock)
        var pos = 0
        for (i in 0 until blockSize) {
            for (b in 0 until blocks) out[pos++] = dataBlocks[b][i]
        }
        for (i in 0 until spec.eccCodewordsPerBlock) {
            for (b in 0 until blocks) out[pos++] = eccBlocks[b][i]
        }
        return out
    }

    private fun maskCondition(mask: Int, x: Int, y: Int): Boolean = when (mask) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> (y / 2 + x / 3) % 2 == 0
        5 -> ((x * y) % 2) + ((x * y) % 3) == 0
        6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0
        else -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0
    }

    private fun writeFormatBits(grid: Array<BooleanArray>, mask: Int) {
        val n = grid.size
        // ECC level L = 01
        val data = (0b01 shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        // First copy (top-left)
        for (i in 0..5) grid[8][i] = ((bits ushr (14 - i)) and 1) != 0
        grid[8][7] = ((bits ushr 8) and 1) != 0
        grid[8][8] = ((bits ushr 7) and 1) != 0
        grid[7][8] = ((bits ushr 6) and 1) != 0
        for (i in 0..5) grid[5 - i][8] = ((bits ushr (5 - i)) and 1) != 0

        // Second copy (bottom-left vertical, top-right horizontal)
        for (i in 0..6) grid[n - 1 - i][8] = ((bits ushr (14 - i)) and 1) != 0
        for (i in 0..7) grid[8][n - 8 + i] = ((bits ushr (7 - i)) and 1) != 0
    }

    private fun penaltyScore(grid: Array<BooleanArray>): Int {
        val n = grid.size
        var score = 0
        for (y in 0 until n) {
            var run = 1
            for (x in 1 until n) {
                if (grid[y][x] == grid[y][x - 1]) run++
                else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        for (x in 0 until n) {
            var run = 1
            for (y in 1 until n) {
                if (grid[y][x] == grid[y - 1][x]) run++
                else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        for (y in 0 until n - 1) {
            for (x in 0 until n - 1) {
                val c = grid[y][x]
                if (grid[y][x + 1] == c && grid[y + 1][x] == c && grid[y + 1][x + 1] == c) score += 3
            }
        }
        return score
    }
}
