package dev.kuml.io.latex

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point

/** Returns the mid-point of the edge route in layout coordinates, or null when empty. */
internal fun routeMidPoint(route: EdgeRoute): Pair<Float, Float>? =
    when (route) {
        is EdgeRoute.Direct -> {
            val mx = (route.source.x + route.target.x) / 2f
            val my = (route.source.y + route.target.y) / 2f
            mx to my
        }
        is EdgeRoute.OrthogonalRounded ->
            midOfPolyline(source = route.source, waypoints = route.waypoints, target = route.target)
        is EdgeRoute.TreeRounded ->
            midOfPolyline(source = route.source, waypoints = route.waypoints, target = route.target)
        is EdgeRoute.Bezier -> {
            val mx = (route.source.x + route.target.x) / 2f
            val my = (route.source.y + route.target.y) / 2f
            mx to my
        }
    }

/**
 * Returns the mid-point of a polyline defined by [source], [waypoints], and [target],
 * or null when the polyline has fewer than two points.
 *
 * The mid-point is the average of the two points flanking the centre index of the
 * assembled point list `[source] + waypoints + [target]`.
 */
internal fun midOfPolyline(
    source: Point,
    waypoints: List<Point>,
    target: Point,
): Pair<Float, Float>? {
    val allPoints =
        buildList {
            add(source)
            addAll(waypoints)
            add(target)
        }
    if (allPoints.size < 2) return null
    val mid = allPoints.size / 2
    val a = allPoints[mid - 1]
    val b = allPoints[mid]
    return (a.x + b.x) / 2f to (a.y + b.y) / 2f
}

/**
 * Cleans a polyline for TikZ (UML-0071): drops points that lie closer than [dupTolPt] to their predecessor and inner
 * points that are collinear with their neighbours (their distance to the line through the neighbours is below
 * [collinearTolPt]). The first and the last point always stay. With `rounded corners` TikZ would otherwise bend the
 * path at every such needless corner and distort the arrow tip.
 */
internal fun normalizePolyline(
    pts: List<Point>,
    dupTolPt: Float = 0.5f,
    collinearTolPt: Float = 0.5f,
): List<Point> {
    if (pts.size < 3) return pts
    val last = pts.last()
    val noDup = ArrayList<Point>(pts.size)
    noDup += pts.first()
    for (i in 1 until pts.size - 1) {
        if (distanceBetween(a = noDup.last(), b = pts[i]) >= dupTolPt) noDup += pts[i]
    }
    // The end point stays; an inner point that sits on top of it is the one to go.
    while (noDup.size > 1 && distanceBetween(a = noDup.last(), b = last) < dupTolPt) noDup.removeAt(noDup.size - 1)
    noDup += last
    val out = ArrayList<Point>(noDup.size)
    for (p in noDup) {
        while (out.size >= 2 && distanceToLine(p = out.last(), a = out[out.size - 2], b = p) < collinearTolPt) {
            out.removeAt(out.size - 1)
        }
        out += p
    }
    return out
}

private fun distanceBetween(
    a: Point,
    b: Point,
): Float = kotlin.math.hypot(b.x - a.x, b.y - a.y)

/** Distance of [p] from the line through [a] and [b]; the distance to [a] when both coincide. */
private fun distanceToLine(
    p: Point,
    a: Point,
    b: Point,
): Float {
    val len = distanceBetween(a = a, b = b)
    if (len < 1e-6f) return distanceBetween(a = p, b = a)
    return kotlin.math.abs((b.x - a.x) * (a.y - p.y) - (a.x - p.x) * (b.y - a.y)) / len
}
