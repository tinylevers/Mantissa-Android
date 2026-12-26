package dev.kosuke.mantissa.core

/**
 * How many structures (fractions, roots, brackets, ...) may sit inside one another in the editor.
 * Parsing, evaluating and drawing all recurse once per level, and no real problem comes close.
 */
const val MAX_EDITOR_NESTING = 64

/** Whether any structure sits more than [limit] levels deep. Stops descending at the limit. */
fun List<MathNode>.nestsDeeperThan(limit: Int): Boolean = any { node ->
    node.slotCount > 0 && (limit <= 0 || (0 until node.slotCount).any { node.slot(it).nestsDeeperThan(limit - 1) })
}
