package dev.kuml.io.svg.ui.validate

import dev.kuml.ui.Device
import dev.kuml.ui.canonicalRank
import dev.kuml.ui.layout.UiInteractiveBox
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.layout.UiRect
import dev.kuml.ui.layout.UiRegionBox
import dev.kuml.ui.layout.UiScreenLayout
import dev.kuml.ui.validate.UiDiagnostic
import dev.kuml.ui.validate.UiDiagnosticText
import dev.kuml.ui.validate.UiRules

/** At most this many region pairs are compared per screen. */
private const val MAX_REGION_PAIRS = 10_000

/** At most this many target/target comparisons are made per screen for the spacing exception. */
private const val MAX_SPACING_COMPARISONS = 200_000

/** Diameter in dp of the circle of WCAG 2.2 success criterion 2.5.8 (target size minimum). */
private const val SPACING_DIAMETER = 24

/**
 * The layout rules UI-A11Y-016 (visual order of the regions) and UI-A11Y-022 (target size). They read the
 * regions and interactive boxes the layout produced. Pure, linear or bounded by a budget, never throws.
 */
internal object UiLayoutRules {
    fun check(
        layout: UiScreenLayout,
        out: MutableList<UiDiagnostic>,
    ) {
        regionOrder(layout = layout, out = out)
        targetSize(layout = layout, out = out)
    }

    /**
     * UI-A11Y-016: a region that comes later in the canonical order (header, navigation, content, footer) must not
     * be drawn before an earlier one. "Before" means above it, or beside it on the left (left-to-right text). Regions
     * without an area are skipped.
     */
    private fun regionOrder(
        layout: UiScreenLayout,
        out: MutableList<UiDiagnostic>,
    ) {
        val boxes = layout.regions.filter { it.rect.width > 0 && it.rect.height > 0 }
        var budget = MAX_REGION_PAIRS
        var cut = false
        scan@ for (a in boxes) {
            var earlier: UiRegionBox? = null
            for (b in boxes) {
                if (b === a) continue
                if (budget <= 0) {
                    cut = true
                    break@scan
                }
                budget -= 1
                if (a.kind.canonicalRank() > b.kind.canonicalRank() && isBefore(a = a.rect, b = b.rect)) {
                    earlier = b
                    break
                }
            }
            if (earlier != null) {
                out +=
                    UiRules.diagnostic(
                        ruleId = "UI-A11Y-016",
                        message =
                            "Region ${UiDiagnosticText.quoted(text = a.id)} (${a.kind}) is drawn before region " +
                                "${UiDiagnosticText.quoted(text = earlier.id)} (${earlier.kind}) but comes after it in reading order.",
                        screenId = layout.screenId,
                        elementId = a.id,
                    )
            }
        }
        if (cut) {
            out +=
                UiRules.diagnostic(
                    ruleId = "UI-A11Y-016",
                    message = "The region order was checked only partly: more than $MAX_REGION_PAIRS region pairs.",
                    screenId = layout.screenId,
                )
        }
    }

    /** `a` is drawn before `b`: entirely above it, or at the same height and entirely to its left. */
    private fun isBefore(
        a: UiRect,
        b: UiRect,
    ): Boolean {
        if (a.y + a.height <= b.y) return true
        val overlapsVertically = a.y < b.y + b.height && b.y < a.y + a.height
        return overlapsVertically && a.x + a.width <= b.x
    }

    /**
     * UI-A11Y-022: every interactive box must be at least as large as the target size of the device (24 dp on
     * the desktop, 48 dp on the phone). On the desktop a smaller target passes when it has enough space around
     * it (WCAG 2.5.8): a circle of 24 dp around its center touches no other target and no circle of another
     * undersized target. On the phone there is no such exception.
     */
    private fun targetSize(
        layout: UiScreenLayout,
        out: MutableList<UiDiagnostic>,
    ) {
        val min = UiLayoutTokens.profile(device = layout.device).targetMin
        val small = layout.interactive.filter { it.rect.width < min || it.rect.height < min }
        if (small.isEmpty()) return
        val allowSpacing = layout.device == Device.Desktop
        val byFrame = layout.interactive.groupBy { it.frameId }
        var budget = MAX_SPACING_COMPARISONS
        for (box in small) {
            var exempt = false
            if (allowSpacing) {
                val (isolated, left) = isolated(box = box, frame = byFrame.getValue(box.frameId), budget = budget, min = min)
                budget = left
                exempt = isolated
            }
            if (!exempt) {
                out +=
                    UiRules.diagnostic(
                        ruleId = "UI-A11Y-022",
                        message =
                            "Target ${UiDiagnosticText.quoted(text = box.sourceId)} is ${box.rect.width}x${box.rect.height} dp, " +
                                "below the minimum of $min x $min dp for ${layout.device}.",
                        screenId = layout.screenId,
                        elementId = box.sourceId,
                    )
            }
        }
    }

    /** Whether the 24 dp circle around [box] stays clear of every other target and of the circles of undersized ones. */
    private fun isolated(
        box: UiInteractiveBox,
        frame: List<UiInteractiveBox>,
        budget: Int,
        min: Int,
    ): Pair<Boolean, Int> {
        var left = budget
        val r2 = SPACING_DIAMETER * SPACING_DIAMETER
        val cx2 = 2 * box.rect.x + box.rect.width
        val cy2 = 2 * box.rect.y + box.rect.height
        for (other in frame) {
            if (other === box) continue
            if (left <= 0) return false to 0
            left -= 1
            val otherSmall = other.rect.width < min || other.rect.height < min
            val ox2 = 2 * other.rect.x + other.rect.width
            val oy2 = 2 * other.rect.y + other.rect.height
            // the circle must clear every other target, undersized ones included ...
            var hit = circleTouchesRect(cx2 = cx2, cy2 = cy2, rect = other.rect, limit = r2)
            if (!hit && otherSmall) {
                // ... and, for an undersized one, its own circle: two circles of the same radius intersect
                // when their centers are closer than the diameter
                val dx = (cx2 - ox2).toLong()
                val dy = (cy2 - oy2).toLong()
                hit = dx * dx + dy * dy < 4L * r2
            }
            if (hit) return false to left
        }
        return true to left
    }

    /** Circle (center doubled to stay integral, radius 12) against a rectangle; touching does not count. */
    private fun circleTouchesRect(
        cx2: Int,
        cy2: Int,
        rect: UiRect,
        limit: Int,
    ): Boolean {
        val dx = distanceDoubled(c2 = cx2, from = 2 * rect.x, to = 2 * (rect.x + rect.width))
        val dy = distanceDoubled(c2 = cy2, from = 2 * rect.y, to = 2 * (rect.y + rect.height))
        // distances are doubled: (2d)^2 < (2r)^2 where 2r is the diameter
        return dx.toLong() * dx + dy.toLong() * dy < limit.toLong()
    }

    private fun distanceDoubled(
        c2: Int,
        from: Int,
        to: Int,
    ): Int =
        when {
            c2 < from -> from - c2
            c2 > to -> c2 - to
            else -> 0
        }
}
