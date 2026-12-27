package dev.kosuke.mantissa.ui.math

import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.MathCursor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Shared math axis baseline (fraction bars, operator middles, calculus centers) across nested nodes.
 */
private val MathAxis = HorizontalAlignmentLine(merger = { old, _ -> old })

private data class CursorState(
    val path: List<MathCursor.Step>,
    val offset: Int,
)

private data class LineAddress(
    val line: Int,
    val path: List<MathCursor.Step> = emptyList(),
) {
    fun entering(index: Int, slot: Int): LineAddress =
        LineAddress(line = line, path = path + MathCursor.Step(index = index, slot = slot))
}

private data class NodeKey(
    val address: LineAddress,
    val index: Int,
)

private class LineCountEntry(
    val count: Int,
    val token: Any,
)

private class NodeSpotEntry(
    val coordinates: LayoutCoordinates,
    val token: Any,
    /** How many digit nodes are drawn here as one text; 1 for a node of its own. */
    val digits: Int,
)

private class EmptySlotEntry(
    val coordinates: LayoutCoordinates,
    val token: Any,
)

private class CaretSpotRegistry {
    var rootCoordinates: LayoutCoordinates? = null
    private val lineCounts = HashMap<LineAddress, LineCountEntry>()
    private val nodeCoordinates = HashMap<NodeKey, NodeSpotEntry>()
    private val emptySlots = HashMap<LineAddress, EmptySlotEntry>()

    fun setLineCount(address: LineAddress, count: Int, token: Any) {
        lineCounts[address] = LineCountEntry(count = count, token = token)
    }

    fun clearLine(address: LineAddress, token: Any) {
        if (lineCounts[address]?.token === token) {
            lineCounts.remove(address)
        }
        if (emptySlots[address]?.token === token) {
            emptySlots.remove(address)
        }
    }

    fun recordNode(key: NodeKey, coordinates: LayoutCoordinates, token: Any, digits: Int = 1) {
        nodeCoordinates[key] = NodeSpotEntry(coordinates = coordinates, token = token, digits = digits)
    }

    fun removeNode(key: NodeKey, token: Any) {
        if (nodeCoordinates[key]?.token === token) {
            nodeCoordinates.remove(key)
        }
    }

    fun recordEmptySlot(address: LineAddress, coordinates: LayoutCoordinates, token: Any) {
        emptySlots[address] = EmptySlotEntry(coordinates = coordinates, token = token)
    }

    fun removeEmptySlot(address: LineAddress, token: Any) {
        if (emptySlots[address]?.token === token) {
            emptySlots.remove(address)
        }
    }

    fun nearestCursor(tapOffset: Offset): MathCursor? {
        val root = rootCoordinates ?: return null
        if (!root.isAttached) return null
        var bestCursor: MathCursor? = null
        var bestDistance = Float.MAX_VALUE

        fun consider(cursor: MathCursor, coords: LayoutCoordinates, fractionX: Float) {
            if (!coords.isAttached) return
            val local = Offset(
                x = coords.size.width * fractionX,
                y = coords.size.height * 0.5f,
            )
            val point = root.localPositionOf(coords, local)
            val dist = hypot(point.x - tapOffset.x, point.y - tapOffset.y)
            if (dist < bestDistance) {
                bestDistance = dist
                bestCursor = cursor
            }
        }

        for ((address, entry) in emptySlots) {
            if (lineCounts[address]?.count == 0) {
                consider(
                    MathCursor(line = address.line, path = address.path, offset = 0),
                    entry.coordinates,
                    0.5f,
                )
            }
        }
        for ((key, entry) in nodeCoordinates) {
            val count = lineCounts[key.address]?.count ?: continue
            if (key.index !in 0 until count) continue
            if (entry.digits > 1) {
                // A group stands for many nodes, so its cursor stop is worked out from where the tap fell.
                if (!entry.coordinates.isAttached) continue
                val x = entry.coordinates.localPositionOf(root, tapOffset).x
                val step = digitBoundary(x, entry.coordinates.size.width, entry.digits)
                if (key.index + step <= count) {
                    consider(
                        MathCursor(line = key.address.line, path = key.address.path, offset = key.index + step),
                        entry.coordinates,
                        step.toFloat() / entry.digits,
                    )
                }
                continue
            }
            consider(
                MathCursor(line = key.address.line, path = key.address.path, offset = key.index),
                entry.coordinates,
                0f,
            )
            if (key.index == count - 1) {
                consider(
                    MathCursor(line = key.address.line, path = key.address.path, offset = count),
                    entry.coordinates,
                    1f,
                )
            }
        }
        return bestCursor
    }
}

private val SPACED_SYMBOLS: Set<String> = setOf(
    "+", "−", "×", "÷", "=", "<", ">", "≤", "≥", "≠", "≈", "·", "∪",
)

private val SIGN_PREDECESSORS: Set<String> = setOf(",", " ", "(", "[", "{")

/**
 * Renders a typeset [MathNode] sequence with stacked fractions, radicals, superscripts,
 * stretchy parentheses/bars, calculus operators, matrices, an optional blinking cursor,
 * and tap-to-place cursor callbacks.
 */
@Composable
fun MathView(
    nodes: List<MathNode>,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp,
    color: Color = Color.Unspecified,
    cursor: MathCursor? = null,
    lineIndex: Int = 0,
    reduceMotion: Boolean = false,
    spokenDescription: String? = null,
    onCursorTap: ((MathCursor) -> Unit)? = null,
    onLongPress: () -> Unit = {},
) {
    val palette = LocalMantissaPalette.current
    val resolvedColor = if (color != Color.Unspecified) color else palette.primaryText
    val resolvedFontSize = if (fontSize.isSpecified) fontSize else 26.sp
    val cursorState = if (cursor != null && cursor.line == lineIndex) {
        CursorState(path = cursor.path, offset = cursor.offset)
    } else {
        null
    }
    val address = if (onCursorTap != null) LineAddress(line = lineIndex) else null
    val registry = if (onCursorTap != null) remember { CaretSpotRegistry() } else null
    val currentOnCursorTap by rememberUpdatedState(onCursorTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentLineIndex by rememberUpdatedState(lineIndex)

    var rootModifier = modifier
    if (spokenDescription != null) {
        rootModifier = rootModifier.semantics(mergeDescendants = true) {
            contentDescription = spokenDescription
        }
    }
    if (onCursorTap != null && registry != null) {
        rootModifier = rootModifier
            .onGloballyPositioned { registry.rootCoordinates = it }
            .pointerInput(registry) {
                detectTapGestures(
                    onLongPress = { currentOnLongPress() },
                    onTap = { tapOffset ->
                        val target = registry.nearestCursor(tapOffset)
                            ?: MathCursor(line = currentLineIndex, path = emptyList(), offset = 0)
                        currentOnCursorTap?.invoke(target)
                    },
                )
            }
    }

    Box(modifier = rootModifier) {
        MathLine(
            nodes = nodes,
            fontSize = resolvedFontSize,
            textColor = resolvedColor,
            cursor = cursorState,
            placeholder = false,
            reduceMotion = reduceMotion,
            hideLeafSemantics = spokenDescription != null,
            address = address,
            registry = registry,
        )
    }
}

private sealed class LineItem {
    data object Caret : LineItem()
    data object EmptyBox : LineItem()
    data class Node(val index: Int) : LineItem()
    data class MatrixWithExponent(val index: Int) : LineItem()
    data class Digits(val start: Int, val end: Int) : LineItem()
}

@Composable
private fun MathLine(
    nodes: List<MathNode>,
    fontSize: TextUnit,
    textColor: Color,
    cursor: CursorState?,
    placeholder: Boolean,
    reduceMotion: Boolean,
    hideLeafSemantics: Boolean,
    address: LineAddress?,
    registry: CaretSpotRegistry?,
) {
    val items = buildList {
        val cursorHere = cursor != null && cursor.path.isEmpty()
        val groups = digitGroups(
            nodes = nodes,
            editable = address != null || cursor != null,
            caret = if (cursorHere) cursor.offset else null,
        )
        var index = 0
        while (index <= nodes.size) {
            if (cursorHere && cursor.offset == index) {
                add(LineItem.Caret)
            }
            if (index < nodes.size) {
                if (nodes[index] is MathNode.Matrix &&
                    index + 1 < nodes.size &&
                    nodes[index + 1] is MathNode.Superscript &&
                    !(cursorHere && cursor.offset == index + 1)
                ) {
                    add(LineItem.MatrixWithExponent(index))
                    index += 2
                    continue
                }
                val groupEnd = groups[index]
                if (groupEnd != null) {
                    add(LineItem.Digits(index, groupEnd))
                    index = groupEnd
                    continue
                }
                add(LineItem.Node(index))
            }
            index += 1
        }
        if (nodes.isEmpty() && placeholder) {
            add(LineItem.EmptyBox)
        }
    }

    if (address != null && registry != null) {
        val lineToken = remember(address) { Any() }
        SideEffect {
            registry.setLineCount(address, nodes.size, lineToken)
        }
        DisposableEffect(address, lineToken) {
            onDispose { registry.clearLine(address, lineToken) }
        }
    }

    MathAxisRow {
        for (item in items) {
            key(item) {
                when (item) {
                    LineItem.Caret -> CaretCursor(fontSize = fontSize, reduceMotion = reduceMotion)
                    LineItem.EmptyBox -> {
                        val boxModifier = if (address != null && registry != null) {
                            val slotToken = remember(address) { Any() }
                            DisposableEffect(address, slotToken) {
                                onDispose { registry.removeEmptySlot(address, slotToken) }
                            }
                            Modifier.onGloballyPositioned { coords ->
                                registry.recordEmptySlot(address, coords, slotToken)
                            }
                        } else {
                            Modifier
                        }
                        PlaceholderBox(fontSize = fontSize, modifier = boxModifier)
                    }
                    is LineItem.Digits -> {
                        val spotModifier = if (address != null && registry != null) {
                            val key = NodeKey(address, item.start)
                            val groupToken = remember(key) { Any() }
                            DisposableEffect(key, groupToken) {
                                onDispose { registry.removeNode(key, groupToken) }
                            }
                            Modifier.onGloballyPositioned { coords ->
                                registry.recordNode(key, coords, groupToken, digits = item.end - item.start)
                            }
                        } else {
                            Modifier
                        }
                        PreserveAxisBox(modifier = spotModifier) {
                            SymbolView(
                                text = buildString {
                                    for (i in item.start until item.end) append((nodes[i] as MathNode.Symbol).text)
                                },
                                fontSize = fontSize,
                                textColor = textColor,
                                isSign = false,
                                hideSemantics = hideLeafSemantics,
                            )
                        }
                    }
                    is LineItem.Node -> {
                        NodeWithSpots(
                            nodes = nodes,
                            index = item.index,
                            fontSize = fontSize,
                            textColor = textColor,
                            cursor = cursor,
                            reduceMotion = reduceMotion,
                            hideLeafSemantics = hideLeafSemantics,
                            address = address,
                            registry = registry,
                        )
                    }
                    is LineItem.MatrixWithExponent -> {
                        val spacingPx = with(LocalDensity.current) {
                            (fontSize.toDp() * 0.05f).roundToPx().coerceAtLeast(1)
                        }
                        MatrixWithExponentLayout(spacingPx = spacingPx) {
                            NodeWithSpots(
                                nodes = nodes,
                                index = item.index,
                                fontSize = fontSize,
                                textColor = textColor,
                                cursor = cursor,
                                reduceMotion = reduceMotion,
                                hideLeafSemantics = hideLeafSemantics,
                                address = address,
                                registry = registry,
                            )
                            NodeWithSpots(
                                nodes = nodes,
                                index = item.index + 1,
                                fontSize = fontSize,
                                textColor = textColor,
                                cursor = cursor,
                                reduceMotion = reduceMotion,
                                hideLeafSemantics = hideLeafSemantics,
                                address = address,
                                registry = registry,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NodeWithSpots(
    nodes: List<MathNode>,
    index: Int,
    fontSize: TextUnit,
    textColor: Color,
    cursor: CursorState?,
    reduceMotion: Boolean,
    hideLeafSemantics: Boolean,
    address: LineAddress?,
    registry: CaretSpotRegistry?,
) {
    val node = nodes[index]
    val childCursor = if (cursor != null && cursor.path.isNotEmpty() && cursor.path[0].index == index) {
        cursor.path[0].slot to CursorState(path = cursor.path.drop(1), offset = cursor.offset)
    } else {
        null
    }
    val isSign = if (index == 0) {
        true
    } else {
        val prev = nodes[index - 1]
        prev is MathNode.Symbol && (prev.text in SPACED_SYMBOLS || prev.text in SIGN_PREDECESSORS)
    }

    val spotModifier = if (address != null && registry != null) {
        val key = NodeKey(address, index)
        val nodeToken = remember(key) { Any() }
        DisposableEffect(key, nodeToken) {
            onDispose { registry.removeNode(key, nodeToken) }
        }
        Modifier.onGloballyPositioned { coords ->
            registry.recordNode(key, coords, nodeToken)
        }
    } else {
        Modifier
    }

    PreserveAxisBox(modifier = spotModifier) {
        MathNodeView(
            node = node,
            fontSize = fontSize,
            textColor = textColor,
            childCursor = childCursor,
            isSign = isSign,
            reduceMotion = reduceMotion,
            hideLeafSemantics = hideLeafSemantics,
            address = address,
            nodeIndex = index,
            registry = registry,
        )
    }
}

@Composable
private fun MathNodeView(
    node: MathNode,
    fontSize: TextUnit,
    textColor: Color,
    childCursor: Pair<Int, CursorState>?,
    isSign: Boolean,
    reduceMotion: Boolean,
    hideLeafSemantics: Boolean,
    address: LineAddress?,
    nodeIndex: Int,
    registry: CaretSpotRegistry?,
) {
    @Composable
    fun Slot(slotNodes: List<MathNode>, slotIndex: Int, scale: Float = 1f) {
        MathLine(
            nodes = slotNodes,
            fontSize = scaledFontSize(fontSize, scale),
            textColor = textColor,
            cursor = if (childCursor?.first == slotIndex) childCursor.second else null,
            placeholder = true,
            reduceMotion = reduceMotion,
            hideLeafSemantics = hideLeafSemantics,
            address = address?.entering(index = nodeIndex, slot = slotIndex),
            registry = registry,
        )
    }

    @Composable
    fun Parenthesised(slotNodes: List<MathNode>, slotIndex: Int) {
        val density = LocalDensity.current
        val sizePx = with(density) { fontSize.toPx() }
        val hPadPx = (sizePx * 0.30f).roundToInt().coerceAtLeast(2)
        val parenWidthPx = sizePx * 0.22f
        val strokeWidthPx = maxOf(with(density) { 1.dp.toPx() }, sizePx * 0.05f)
        PaddedAxisBox(
            startPx = hPadPx,
            endPx = hPadPx,
            modifier = Modifier.drawBehind {
                drawParen(
                    opensRight = true,
                    rect = Rect(0f, 0f, parenWidthPx, size.height),
                    color = textColor,
                    strokeWidth = strokeWidthPx,
                )
                drawParen(
                    opensRight = false,
                    rect = Rect(size.width - parenWidthPx, 0f, size.width, size.height),
                    color = textColor,
                    strokeWidth = strokeWidthPx,
                )
            },
        ) {
            Slot(slotNodes, slotIndex)
        }
    }

    when (node) {
        is MathNode.Symbol -> {
            SymbolView(
                text = node.text,
                fontSize = fontSize,
                textColor = textColor,
                isSign = isSign,
                hideSemantics = hideLeafSemantics,
            )
        }

        is MathNode.Fraction -> {
            val density = LocalDensity.current
            val sizePx = with(density) { fontSize.toPx() }
            val spacingPx = (sizePx * 0.08f).roundToInt().coerceAtLeast(1)
            val barPadPx = (sizePx * 0.04f).roundToInt().coerceAtLeast(1)
            val outerPadPx = (sizePx * 0.03f).roundToInt().coerceAtLeast(1)
            val barThicknessPx = maxOf(with(density) { 1.dp.toPx() }, sizePx * 0.055f).roundToInt().coerceAtLeast(1)

            // The rule is drawn, not measured as a child: under 1/5000! it is wider than Constraints can describe.
            var barTop by remember { mutableIntStateOf(0) }
            Layout(
                content = {
                    Slot(node.numerator, 0)
                    Slot(node.denominator, 1)
                },
                modifier = Modifier.drawBehind {
                    drawRect(
                        color = textColor,
                        topLeft = Offset(outerPadPx.toFloat(), barTop.toFloat()),
                        size = Size(size.width - outerPadPx * 2, barThicknessPx.toFloat()),
                    )
                },
            ) { measurables, constraints ->
                val childConstraints = constraints.copy(
                    minWidth = 0,
                    minHeight = 0,
                    maxWidth = Constraints.Infinity,
                    maxHeight = Constraints.Infinity,
                )
                val num = measurables[0].measure(childConstraints)
                val den = measurables[1].measure(childConstraints)

                val totalWidth = maxOf(num.width, den.width) + barPadPx * 2 + outerPadPx * 2
                barTop = num.height + spacingPx
                val denTop = num.height + spacingPx + barThicknessPx + spacingPx
                val barAxisY = num.height + spacingPx + barThicknessPx / 2

                layout(totalWidth, denTop + den.height, alignmentLines = mapOf(MathAxis to barAxisY)) {
                    num.placeRelative((totalWidth - num.width) / 2, 0)
                    den.placeRelative((totalWidth - den.width) / 2, denTop)
                }
            }
        }

        is MathNode.Radical -> {
            val density = LocalDensity.current
            val sizePx = with(density) { fontSize.toPx() }
            val topPadPx = (sizePx * 0.20f).roundToInt().coerceAtLeast(2)
            val startPadPx = (sizePx * 0.75f).roundToInt().coerceAtLeast(4)
            val endPadPx = (sizePx * 0.10f).roundToInt().coerceAtLeast(1)
            val bottomPadPx = (sizePx * 0.04f).roundToInt().coerceAtLeast(1)
            val signWidthPx = sizePx * 0.70f
            val strokeWidthPx = maxOf(with(density) { 1.dp.toPx() }, sizePx * 0.05f)
            val overlapPx = (sizePx * 0.45f).roundToInt()
            val indexRaisePx = (sizePx * 0.30f).roundToInt()
            val radicandSlot = if (node.index == null) 0 else 1

            @Composable
            fun RadicandContent() {
                PaddedAxisBox(
                    startPx = startPadPx,
                    topPx = topPadPx,
                    endPx = endPadPx,
                    bottomPx = bottomPadPx,
                    modifier = Modifier.drawBehind {
                        val w = minOf(signWidthPx, size.width)
                        val h = size.height
                        val path = Path().apply {
                            moveTo(w * 0.05f, h * 0.60f)
                            lineTo(w * 0.30f, h * 0.52f)
                            lineTo(w * 0.55f, h * 0.97f)
                            lineTo(w * 0.95f, h * 0.05f)
                            lineTo(size.width, h * 0.05f)
                        }
                        drawPath(
                            path = path,
                            color = textColor,
                            style = Stroke(
                                width = strokeWidthPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    },
                ) {
                    Slot(node.radicand, radicandSlot)
                }
            }

            if (node.index == null) {
                RadicandContent()
            } else {
                Layout(
                    content = {
                        Slot(node.index!!, 0, scale = 0.55f)
                        RadicandContent()
                    },
                ) { measurables, constraints ->
                    val childConstraints = constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxWidth = Constraints.Infinity,
                        maxHeight = Constraints.Infinity,
                    )
                    val indexPlaceable = measurables[0].measure(childConstraints)
                    val radicandPlaceable = measurables[1].measure(childConstraints)

                    val radicandAxis = radicandPlaceable[MathAxis].let {
                        if (it != AlignmentLine.Unspecified) it else radicandPlaceable.height / 2
                    }
                    val radicandX = maxOf(0, indexPlaceable.width - overlapPx)
                    val rawIndexY = radicandAxis - indexPlaceable.height / 2 - indexRaisePx
                    val radicandY = maxOf(0, -rawIndexY)
                    val indexY = rawIndexY + radicandY

                    val totalWidth = maxOf(radicandX + radicandPlaceable.width, indexPlaceable.width)
                    val totalHeight = maxOf(radicandY + radicandPlaceable.height, indexY + indexPlaceable.height)
                    val totalAxis = radicandY + radicandAxis

                    layout(totalWidth, totalHeight, alignmentLines = mapOf(MathAxis to totalAxis)) {
                        indexPlaceable.placeRelative(0, indexY)
                        radicandPlaceable.placeRelative(radicandX, radicandY)
                    }
                }
            }
        }

        is MathNode.Superscript -> {
            val offsetPx = with(LocalDensity.current) { (fontSize.toPx() * 0.12f).roundToInt() }
            Layout(content = { Slot(node.content, 0, scale = 0.68f) }) { measurables, constraints ->
                val p = measurables[0].measure(
                    constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxWidth = Constraints.Infinity,
                        maxHeight = Constraints.Infinity,
                    ),
                )
                layout(p.width, p.height, alignmentLines = mapOf(MathAxis to p.height + offsetPx)) {
                    p.placeRelative(0, 0)
                }
            }
        }

        is MathNode.Group -> Parenthesised(node.content, 0)

        is MathNode.Function -> {
            val spacingPx = with(LocalDensity.current) { (fontSize.toPx() * 0.04f).roundToInt().coerceAtLeast(1) }
            MathAxisRow(spacingPx = spacingPx) {
                WordText(
                    text = displayFunctionName(node.name),
                    fontSize = fontSize,
                    textColor = textColor,
                    hideSemantics = hideLeafSemantics,
                )
                Parenthesised(node.argument, 0)
            }
        }

        is MathNode.Absolute -> {
            val density = LocalDensity.current
            val sizePx = with(density) { fontSize.toPx() }
            val hPadPx = (sizePx * 0.22f).roundToInt().coerceAtLeast(2)
            val barWidthPx = maxOf(with(density) { 1.dp.toPx() }, sizePx * 0.05f)
            PaddedAxisBox(
                startPx = hPadPx,
                endPx = hPadPx,
                modifier = Modifier.drawBehind {
                    drawRect(color = textColor, topLeft = Offset.Zero, size = Size(barWidthPx, size.height))
                    drawRect(
                        color = textColor,
                        topLeft = Offset(size.width - barWidthPx, 0f),
                        size = Size(barWidthPx, size.height),
                    )
                },
            ) {
                Slot(node.content, 0)
            }
        }

        is MathNode.Logarithm -> {
            val density = LocalDensity.current
            val sizePx = with(density) { fontSize.toPx() }
            val spacingPx = (sizePx * 0.04f).roundToInt().coerceAtLeast(1)
            val baseDropPx = (sizePx * 0.18f).roundToInt()

            MathAxisRow(spacingPx = spacingPx) {
                WordText(
                    text = "log",
                    fontSize = fontSize,
                    textColor = textColor,
                    hideSemantics = hideLeafSemantics,
                )
                Layout(content = { Slot(node.base, 0, scale = 0.6f) }) { measurables, constraints ->
                    val p = measurables[0].measure(
                        constraints.copy(
                            minWidth = 0,
                            minHeight = 0,
                            maxWidth = Constraints.Infinity,
                            maxHeight = Constraints.Infinity,
                        ),
                    )
                    layout(p.width, p.height, alignmentLines = mapOf(MathAxis to -baseDropPx)) {
                        p.placeRelative(0, 0)
                    }
                }
                Parenthesised(node.argument, 1)
            }
        }

        is MathNode.Calculus -> {
            CalculusNodeView(
                kind = node.kind,
                slots = node.slots,
                fontSize = fontSize,
                textColor = textColor,
                hideLeafSemantics = hideLeafSemantics,
                slot = { slotNodes, idx, scale -> Slot(slotNodes, idx, scale) },
                parenthesised = { slotNodes, idx -> Parenthesised(slotNodes, idx) },
            )
        }

        is MathNode.Matrix -> {
            val density = LocalDensity.current
            val sizePx = with(density) { fontSize.toPx() }
            val scale = when {
                node.rows > 12 -> 0.55f
                node.rows > 6 -> 0.72f
                else -> 1f
            }
            val hSpacingPx = (sizePx * 0.80f * scale).roundToInt().coerceAtLeast(2)
            val vSpacingPx = (sizePx * 0.30f * scale).roundToInt().coerceAtLeast(2)
            val minCellWidthPx = (sizePx * 0.60f * scale).roundToInt().coerceAtLeast(4)
            val minCellHeightPx = (sizePx * 1.20f * scale).roundToInt().coerceAtLeast(8)
            val outerHPadPx = (sizePx * 0.40f).roundToInt().coerceAtLeast(4)
            val outerVPadPx = (sizePx * 0.10f).roundToInt().coerceAtLeast(2)
            val bracketWidthPx = sizePx * 0.18f
            val strokeWidthPx = maxOf(with(density) { 1.dp.toPx() }, sizePx * 0.05f)

            PaddedAxisBox(
                startPx = outerHPadPx,
                topPx = outerVPadPx,
                endPx = outerHPadPx,
                bottomPx = outerVPadPx,
                centerAxis = true,
                modifier = Modifier.drawBehind {
                    drawBracket(
                        opensRight = true,
                        rect = Rect(0f, 0f, bracketWidthPx, size.height),
                        color = textColor,
                        strokeWidth = strokeWidthPx,
                    )
                    drawBracket(
                        opensRight = false,
                        rect = Rect(size.width - bracketWidthPx, 0f, size.width, size.height),
                        color = textColor,
                        strokeWidth = strokeWidthPx,
                    )
                },
            ) {
                Layout(
                    content = {
                        val totalCells = node.rows * node.columns
                        for (cellIndex in 0 until totalCells) {
                            val cellNodes = node.cells.getOrElse(cellIndex) { emptyList() }
                            Slot(cellNodes, cellIndex, scale = scale)
                        }
                    },
                ) { measurables, constraints ->
                    val rows = node.rows.coerceAtLeast(1)
                    val cols = node.columns.coerceAtLeast(1)
                    val childConstraints = constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxWidth = Constraints.Infinity,
                        maxHeight = Constraints.Infinity,
                    )
                    val placeables = measurables.map { it.measure(childConstraints) }
                    val colWidths = IntArray(cols) { minCellWidthPx }
                    val rowHeights = IntArray(rows) { minCellHeightPx }
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            val idx = r * cols + c
                            if (idx < placeables.size) {
                                val p = placeables[idx]
                                colWidths[c] = maxOf(colWidths[c], p.width)
                                rowHeights[r] = maxOf(rowHeights[r], p.height)
                            }
                        }
                    }
                    val totalWidth = colWidths.sum() + hSpacingPx * (cols - 1).coerceAtLeast(0)
                    val totalHeight = rowHeights.sum() + vSpacingPx * (rows - 1).coerceAtLeast(0)

                    layout(totalWidth, totalHeight, alignmentLines = mapOf(MathAxis to totalHeight / 2)) {
                        var y = 0
                        for (r in 0 until rows) {
                            var x = 0
                            val rh = rowHeights[r]
                            for (c in 0 until cols) {
                                val cw = colWidths[c]
                                val idx = r * cols + c
                                if (idx < placeables.size) {
                                    val p = placeables[idx]
                                    p.placeRelative(x + (cw - p.width) / 2, y + (rh - p.height) / 2)
                                }
                                x += cw + hSpacingPx
                            }
                            y += rh + vSpacingPx
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalculusNodeView(
    kind: CalculusKind,
    slots: List<List<MathNode>>,
    fontSize: TextUnit,
    textColor: Color,
    hideLeafSemantics: Boolean,
    slot: @Composable (List<MathNode>, Int, Float) -> Unit,
    parenthesised: @Composable (List<MathNode>, Int) -> Unit,
) {
    val density = LocalDensity.current
    val sizePx = with(density) { fontSize.toPx() }
    val s0 = slots.getOrElse(0) { emptyList() }
    val s1 = slots.getOrElse(1) { emptyList() }
    val s2 = slots.getOrElse(2) { emptyList() }
    val s3 = slots.getOrElse(3) { emptyList() }

    when (kind) {
        CalculusKind.Integral -> {
            val rowSpacingPx = (sizePx * 0.10f).roundToInt().coerceAtLeast(1)
            val vSpacingPx = (sizePx * 0.10f).roundToInt().coerceAtLeast(1)
            val dSpacingPx = (sizePx * 0.05f).roundToInt().coerceAtLeast(1)

            MathAxisRow(spacingPx = rowSpacingPx) {
                CenteredVerticalStack(spacingPx = vSpacingPx, axisMode = StackAxisMode.Center) {
                    slot(s3, 3, 0.6f)
                    WordText("∫", scaledFontSize(fontSize, 1.5f), textColor, hideLeafSemantics)
                    slot(s2, 2, 0.6f)
                }
                slot(s0, 0, 1f)
                MathAxisRow(spacingPx = dSpacingPx) {
                    WordText("d", fontSize, textColor, hideLeafSemantics)
                    slot(s1, 1, 1f)
                }
            }
        }

        CalculusKind.Sum -> {
            val rowSpacingPx = (sizePx * 0.10f).roundToInt().coerceAtLeast(1)
            val vSpacingPx = (sizePx * 0.06f).roundToInt().coerceAtLeast(1)
            val eqSpacingPx = (sizePx * 0.02f).roundToInt().coerceAtLeast(1)

            MathAxisRow(spacingPx = rowSpacingPx) {
                CenteredVerticalStack(spacingPx = vSpacingPx, axisMode = StackAxisMode.Center) {
                    slot(s3, 3, 0.6f)
                    WordText("Σ", scaledFontSize(fontSize, 1.35f), textColor, hideLeafSemantics)
                    MathAxisRow(spacingPx = eqSpacingPx) {
                        slot(s1, 1, 0.6f)
                        WordText("=", scaledFontSize(fontSize, 0.6f), textColor, hideLeafSemantics)
                        slot(s2, 2, 0.6f)
                    }
                }
                slot(s0, 0, 1f)
            }
        }

        CalculusKind.Limit -> {
            val rowSpacingPx = (sizePx * 0.12f).roundToInt().coerceAtLeast(1)
            val vSpacingPx = (sizePx * 0.02f).roundToInt().coerceAtLeast(1)
            val arrowSpacingPx = (sizePx * 0.02f).roundToInt().coerceAtLeast(1)

            MathAxisRow(spacingPx = rowSpacingPx) {
                CenteredVerticalStack(spacingPx = vSpacingPx, axisMode = StackAxisMode.FirstChildCenter) {
                    WordText("lim", fontSize, textColor, hideLeafSemantics)
                    MathAxisRow(spacingPx = arrowSpacingPx) {
                        slot(s1, 1, 0.6f)
                        WordText("→", scaledFontSize(fontSize, 0.6f), textColor, hideLeafSemantics)
                        slot(s2, 2, 0.6f)
                    }
                }
                slot(s0, 0, 1f)
            }
        }

        CalculusKind.Derivative -> {
            val rowSpacingPx = (sizePx * 0.05f).roundToInt().coerceAtLeast(1)
            val vSpacingPx = (sizePx * 0.06f).roundToInt().coerceAtLeast(1)
            val dSpacingPx = (sizePx * 0.02f).roundToInt().coerceAtLeast(1)
            val hPadPx = (sizePx * 0.03f).roundToInt().coerceAtLeast(1)
            val minBarWidthPx = (sizePx * 1.15f).roundToInt().coerceAtLeast(8)
            val barThicknessPx = maxOf(with(density) { 1.dp.toPx() }, sizePx * 0.055f).roundToInt().coerceAtLeast(1)

            MathAxisRow(spacingPx = rowSpacingPx) {
                Layout(
                    content = {
                        WordText("d", scaledFontSize(fontSize, 0.85f), textColor, hideLeafSemantics)
                        Box(Modifier.background(textColor))
                        MathAxisRow(spacingPx = dSpacingPx) {
                            WordText("d", scaledFontSize(fontSize, 0.85f), textColor, hideLeafSemantics)
                            slot(s1, 1, 0.85f)
                        }
                    },
                ) { measurables, constraints ->
                    val childConstraints = constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxWidth = Constraints.Infinity,
                        maxHeight = Constraints.Infinity,
                    )
                    val topD = measurables[0].measure(childConstraints)
                    val bottom = measurables[2].measure(childConstraints)
                    val barWidth = maxOf(minBarWidthPx, topD.width, bottom.width)
                    val bar = measurables[1].measure(Constraints.fixed(barWidth, barThicknessPx))

                    val totalWidth = barWidth + hPadPx * 2
                    val barTop = topD.height + vSpacingPx
                    val barAxisY = barTop + barThicknessPx / 2
                    val totalHeight = barTop + barThicknessPx + vSpacingPx + bottom.height

                    layout(totalWidth, totalHeight, alignmentLines = mapOf(MathAxis to barAxisY)) {
                        topD.placeRelative((totalWidth - topD.width) / 2, 0)
                        bar.placeRelative(hPadPx, barTop)
                        bottom.placeRelative((totalWidth - bottom.width) / 2, barTop + barThicknessPx + vSpacingPx)
                    }
                }
                parenthesised(s0, 0)
            }
        }
    }
}

private enum class StackAxisMode {
    Center,
    FirstChildCenter,
}

@Composable
private fun CenteredVerticalStack(
    spacingPx: Int,
    axisMode: StackAxisMode,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, constraints ->
        val childConstraints = constraints.copy(
            minWidth = 0,
            minHeight = 0,
            maxWidth = Constraints.Infinity,
            maxHeight = Constraints.Infinity,
        )
        val placeables = measurables.map { it.measure(childConstraints) }
        val totalWidth = placeables.maxOfOrNull { it.width } ?: 0
        val totalHeight = placeables.sumOf { it.height } + spacingPx * (placeables.size - 1).coerceAtLeast(0)
        val axisY = when (axisMode) {
            StackAxisMode.Center -> totalHeight / 2
            StackAxisMode.FirstChildCenter -> (placeables.firstOrNull()?.height ?: 0) / 2
        }
        layout(totalWidth, totalHeight, alignmentLines = mapOf(MathAxis to axisY)) {
            var y = 0
            for (p in placeables) {
                p.placeRelative((totalWidth - p.width) / 2, y)
                y += p.height + spacingPx
            }
        }
    }
}

@Composable
private fun MathAxisRow(
    modifier: Modifier = Modifier,
    spacingPx: Int = 0,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val childConstraints = constraints.copy(
            minWidth = 0,
            minHeight = 0,
            maxWidth = Constraints.Infinity,
            maxHeight = Constraints.Infinity,
        )
        val placeables = measurables.map { it.measure(childConstraints) }
        if (placeables.isEmpty()) {
            val w = constraints.minWidth.coerceAtLeast(0)
            val h = constraints.minHeight.coerceAtLeast(0)
            return@Layout layout(w, h, mapOf(MathAxis to h / 2)) {}
        }
        val axes = placeables.map { p ->
            val axis = p[MathAxis]
            if (axis != AlignmentLine.Unspecified) axis else p.height / 2
        }
        val maxAbove = axes.maxOrNull() ?: 0
        val maxBelow = placeables.indices.maxOfOrNull { i -> placeables[i].height - axes[i] } ?: 0
        val rawHeight = (maxAbove + maxBelow).coerceAtLeast(0)
        val rawWidth = placeables.sumOf { it.width } + spacingPx * (placeables.size - 1).coerceAtLeast(0)

        layout(
            width = rawWidth.coerceAtLeast(constraints.minWidth),
            height = rawHeight.coerceAtLeast(constraints.minHeight),
            alignmentLines = mapOf(MathAxis to maxAbove),
        ) {
            var x = 0
            for (i in placeables.indices) {
                val p = placeables[i]
                p.placeRelative(x, maxAbove - axes[i])
                x += p.width + spacingPx
            }
        }
    }
}

@Composable
private fun MatrixWithExponentLayout(
    spacingPx: Int,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, constraints ->
        val childConstraints = constraints.copy(
            minWidth = 0,
            minHeight = 0,
            maxWidth = Constraints.Infinity,
            maxHeight = Constraints.Infinity,
        )
        val matrix = measurables[0].measure(childConstraints)
        val exponent = measurables[1].measure(childConstraints)
        val matrixAxis = matrix[MathAxis].let { if (it != AlignmentLine.Unspecified) it else matrix.height / 2 }
        val totalWidth = matrix.width + spacingPx + exponent.width
        val totalHeight = maxOf(matrix.height, exponent.height)
        layout(totalWidth, totalHeight, alignmentLines = mapOf(MathAxis to matrixAxis)) {
            matrix.placeRelative(0, 0)
            exponent.placeRelative(matrix.width + spacingPx, 0)
        }
    }
}

@Composable
private fun PreserveAxisBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val p = measurables[0].measure(constraints)
        val axis = p[MathAxis].let { if (it != AlignmentLine.Unspecified) it else p.height / 2 }
        layout(p.width, p.height, alignmentLines = mapOf(MathAxis to axis)) {
            p.placeRelative(0, 0)
        }
    }
}

@Composable
private fun PaddedAxisBox(
    modifier: Modifier = Modifier,
    startPx: Int = 0,
    topPx: Int = 0,
    endPx: Int = 0,
    bottomPx: Int = 0,
    centerAxis: Boolean = false,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val p = measurables[0].measure(
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = Constraints.Infinity,
                maxHeight = Constraints.Infinity,
            ),
        )
        val totalWidth = p.width + startPx + endPx
        val totalHeight = p.height + topPx + bottomPx
        val axis = if (centerAxis) {
            totalHeight / 2
        } else {
            val childAxis = p[MathAxis].let { if (it != AlignmentLine.Unspecified) it else p.height / 2 }
            childAxis + topPx
        }
        layout(totalWidth, totalHeight, alignmentLines = mapOf(MathAxis to axis)) {
            p.placeRelative(startPx, topPx)
        }
    }
}

@Composable
private fun SymbolView(
    text: String,
    fontSize: TextUnit,
    textColor: Color,
    isSign: Boolean,
    hideSemantics: Boolean,
) {
    val isOperation = text in SPACED_SYMBOLS && !(isSign && (text == "+" || text == "−"))
    // A slanted letter leans out of its box a little.
    val padding = if (isOperation) 0.20f else if (text.isMathVariable()) 0.025f else 0f
    val hPadPx = if (padding > 0f) {
        with(LocalDensity.current) { (fontSize.toPx() * padding).roundToInt().coerceAtLeast(1) }
    } else {
        0
    }
    val textModifier = if (hideSemantics) Modifier.clearAndSetSemantics {} else Modifier
    val isVariable = text.isMathVariable()
    // The axis of the upright font, measured from its baseline, so that a letter in the other font stands on the same line.
    val measurer = rememberTextMeasurer()
    val upright = LocalTextStyle.current.merge(TextStyle(fontSize = fontSize, fontFeatureSettings = "tnum"))
    val axisAboveBaseline = if (isVariable) {
        remember(upright) { measurer.measure("0", upright).let { it.firstBaseline - it.size.height / 2f } }
    } else {
        0f
    }
    Layout(
        content = {
            Text(
                text = text,
                color = textColor,
                fontSize = fontSize,
                fontFamily = if (isVariable) FontFamily.Serif else null,
                fontStyle = if (isVariable) FontStyle.Italic else null,
                maxLines = 1,
                softWrap = false,
                style = LocalTextStyle.current.merge(TextStyle(fontFeatureSettings = "tnum")),
                modifier = textModifier,
            )
        },
    ) { measurables, constraints ->
        val p = measurables[0].measure(
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = Constraints.Infinity,
                maxHeight = Constraints.Infinity,
            ),
        )
        val axis = if (isVariable) (p[FirstBaseline] - axisAboveBaseline).roundToInt() else p.height / 2
        val totalWidth = p.width + hPadPx * 2
        layout(totalWidth, p.height, alignmentLines = mapOf(MathAxis to axis)) {
            p.placeRelative(hPadPx, 0)
        }
    }
}

/**
 * A single Latin or small Greek letter stands for a number (a variable, `e`, `i`) and is set in an italic serif, as in a
 * textbook, so that the letter x cannot be taken for the times sign. π is left upright.
 */
fun String.isMathVariable(): Boolean {
    val letter = singleOrNull() ?: return false
    return letter != 'π' && (letter in 'a'..'z' || letter in 'A'..'Z' || letter in 'α'..'ω')
}

@Composable
private fun WordText(
    text: String,
    fontSize: TextUnit,
    textColor: Color,
    hideSemantics: Boolean,
) {
    val textModifier = if (hideSemantics) Modifier.clearAndSetSemantics {} else Modifier
    Layout(
        content = {
            Text(
                text = text,
                color = textColor,
                fontSize = fontSize,
                maxLines = 1,
                softWrap = false,
                modifier = textModifier,
            )
        },
    ) { measurables, constraints ->
        val p = measurables[0].measure(
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = Constraints.Infinity,
                maxHeight = Constraints.Infinity,
            ),
        )
        layout(p.width, p.height, alignmentLines = mapOf(MathAxis to p.height / 2)) {
            p.placeRelative(0, 0)
        }
    }
}

/** Set round the line with the cursor, so that whatever scrolls it can bring the cursor into view. */
val LocalCaretRequester = compositionLocalOf<BringIntoViewRequester?> { null }

@Composable
private fun CaretCursor(
    fontSize: TextUnit,
    reduceMotion: Boolean,
) {
    val palette = LocalMantissaPalette.current
    val density = LocalDensity.current
    val caretHeight = with(density) { (fontSize.toPx() * 1.15f).toDp() }
    val alpha = if (reduceMotion) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "math_caret")
        val animated by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 550),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "caret_alpha",
        )
        animated
    }
    val requester = LocalCaretRequester.current
    Layout(
        modifier = if (requester != null) Modifier.bringIntoViewRequester(requester) else Modifier,
        content = {
            Box(
                modifier = Modifier
                    .size(width = 2.dp, height = caretHeight)
                    .background(palette.accent.copy(alpha = alpha)),
            )
        },
    ) { measurables, constraints ->
        val p = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(p.width, p.height, alignmentLines = mapOf(MathAxis to p.height / 2)) {
            p.placeRelative(0, 0)
        }
    }
}

@Composable
private fun PlaceholderBox(
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val density = LocalDensity.current
    val boxWidth = with(density) { (fontSize.toPx() * 0.55f).toDp() }
    val boxHeight = with(density) { (fontSize.toPx() * 0.75f).toDp() }
    val hPadPx = with(density) { 1.dp.roundToPx() }
    Layout(
        content = {
            Box(
                modifier = Modifier
                    .size(width = boxWidth, height = boxHeight)
                    .drawBehind {
                        drawRoundRect(
                            color = palette.emptySlotStroke,
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(2.5.dp.toPx(), 2.dp.toPx()),
                                    0f,
                                ),
                            ),
                        )
                    },
            )
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val p = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(p.width + hPadPx * 2, p.height, alignmentLines = mapOf(MathAxis to p.height / 2)) {
            p.placeRelative(hPadPx, 0)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawParen(
    opensRight: Boolean,
    rect: Rect,
    color: Color,
    strokeWidth: Float,
) {
    val near = if (opensRight) rect.right else rect.left
    val far = if (opensRight) rect.left else rect.right
    val midY = (rect.top + rect.bottom) * 0.5f
    val path = Path().apply {
        moveTo(near, rect.top)
        quadraticTo(far, midY, near, rect.bottom)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBracket(
    opensRight: Boolean,
    rect: Rect,
    color: Color,
    strokeWidth: Float,
) {
    val near = if (opensRight) rect.right else rect.left
    val far = if (opensRight) rect.left else rect.right
    val path = Path().apply {
        moveTo(near, rect.top)
        lineTo(far, rect.top)
        lineTo(far, rect.bottom)
        lineTo(near, rect.bottom)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Miter),
    )
}

private fun displayFunctionName(name: String): String = when (name) {
    "diff" -> "d/dx"
    "int" -> "∫"
    "sum" -> "Σ"
    else -> name
}

private fun scaledFontSize(base: TextUnit, scale: Float): TextUnit =
    (base.value * scale).coerceAtLeast(4f).sp
