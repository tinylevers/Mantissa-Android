package dev.kosuke.mantissa.core

/**
 * How many structures (fractions, roots, brackets, ...) may sit inside one another in the editor. Reading and drawing a
 * formula recurse through them, and far enough down the app runs out of stack. No formula written by hand comes near this, and
 * the parser accepts what it gives (`Parser.MAXIMUM_NESTING`: a box is written with two levels of brackets at most).
 */
const val MAX_EDITOR_NESTING = 20

/** Whether any structure sits more than [limit] levels deep. Stops descending at the limit. */
fun List<MathNode>.nestsDeeperThan(limit: Int): Boolean = any { node ->
    node.slotCount > 0 && (limit <= 0 || (0 until node.slotCount).any { node.slot(it).nestsDeeperThan(limit - 1) })
}
