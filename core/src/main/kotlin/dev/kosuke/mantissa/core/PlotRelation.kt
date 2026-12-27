package dev.kosuke.mantissa.core

/**
 * An implicit curve or inequality region in `(x, y)`, comparing `expression` (`left - right`) against zero.
 */
class PlotRelation(
    val expression: Expr,
    val kind: Kind,
) {
    enum class Kind {
        Equal,
        Less,
        LessOrEqual,
        Greater,
        GreaterOrEqual,
    }

    /** The value with what rounding may have done to it, for where the relation is read along a graph. */
    internal val bounded: BoundedFunction = DoubleCompiler.compileBounded(expression)

    val evaluate: PlaneFunction = { x, y -> bounded(Bounded.exact(x), Bounded.exact(y)).value }

    val isRegion: Boolean
        get() = kind != Kind.Equal

    val includesBoundary: Boolean
        get() = kind != Kind.Less && kind != Kind.Greater

    fun holds(value: Double): Boolean = when (kind) {
        Kind.Equal -> value == 0.0
        Kind.Less -> value < 0.0
        Kind.LessOrEqual -> value <= 0.0
        Kind.Greater -> value > 0.0
        Kind.GreaterOrEqual -> value >= 0.0
    }
}

/** A data point drawn on a scatter/regression plot. */
data class PlotDataPoint(
    val x: Double,
    val y: Double,
)

/** Everything an input asks to draw: explicit functions, implicit curves/regions, and scatter data points. */
data class PlotContent(
    val functions: List<PlotFunction> = emptyList(),
    val relations: List<PlotRelation> = emptyList(),
    val points: List<PlotDataPoint> = emptyList(),
) {
    val isEmpty: Boolean
        get() = functions.isEmpty() && relations.isEmpty() && points.isEmpty()

    fun drawsSameAs(other: PlotContent): Boolean =
        functions.map { it.expression } == other.functions.map { it.expression } &&
            relations.map { it.expression } == other.relations.map { it.expression } &&
            relations.map { it.kind } == other.relations.map { it.kind } &&
            points == other.points
}

/**
 * Classifies [text] into plottable functions, implicit curves/regions, or regression scatter + curve data.
 */
fun Calculator.plotContent(text: String): PlotContent {
    regressionContent(text)?.let { return it }
    val functions = plotFunctions(text)
    if (functions.isNotEmpty()) return PlotContent(functions = functions)
    val statement = try {
        Parser.parse(text)
    } catch (_: ParseException) {
        return PlotContent()
    }
    val builder = Builder(angleUnit = settings.angleUnit)

    fun relation(stmt: Statement): PlotRelation? {
        if (stmt !is Statement.Relation) return null
        val chain = stmt.chain
        if (chain.links.size != 1) return null
        val kind = when (chain.links[0].op) {
            RelationOperator.Equal -> PlotRelation.Kind.Equal
            RelationOperator.Less -> PlotRelation.Kind.Less
            RelationOperator.LessOrEqual -> PlotRelation.Kind.LessOrEqual
            RelationOperator.Greater -> PlotRelation.Kind.Greater
            RelationOperator.GreaterOrEqual -> PlotRelation.Kind.GreaterOrEqual
            RelationOperator.NotEqual -> return null
        }
        val left = try {
            builder.build(chain.first)
        } catch (_: MathException) {
            return null
        }
        val right = try {
            builder.build(chain.links[0].operand)
        } catch (_: MathException) {
            return null
        }
        val difference = left - right
        val symbols = difference.freeSymbols
        if (symbols.isEmpty() || !symbols.all { it == "x" || it == "y" } || difference.containsImaginaryUnit) {
            return null
        }
        return PlotRelation(expression = difference, kind = kind)
    }

    return when (statement) {
        is Statement.System -> {
            val fns = mutableListOf<PlotFunction>()
            val rels = mutableListOf<PlotRelation>()
            for (line in statement.parts) {
                val fn = plotLine(line, builder)
                if (fn != null) {
                    fns.add(fn)
                } else {
                    val rel = relation(line) ?: return PlotContent()
                    rels.add(rel)
                }
            }
            PlotContent(functions = fns, relations = rels)
        }
        else -> {
            val single = relation(statement) ?: return PlotContent()
            PlotContent(relations = listOf(single))
        }
    }
}
