package org.abdat.syncboard.latex.domain

/** A tap-to-insert key of the math keyboard (SRS REQ-3.3.2). */
data class MathSymbol(val label: String, val latex: String)

enum class SymbolCategory { Greek, Operators, Calculus, Relations, Arrows, Sets }

object MathSymbols {

    private fun cmd(label: String, name: String) = MathSymbol(label, "\\$name ")

    val byCategory: Map<SymbolCategory, List<MathSymbol>> = mapOf(
        SymbolCategory.Greek to listOf(
            cmd("α", "alpha"), cmd("β", "beta"), cmd("γ", "gamma"), cmd("δ", "delta"),
            cmd("ε", "epsilon"), cmd("θ", "theta"), cmd("λ", "lambda"), cmd("μ", "mu"),
            cmd("π", "pi"), cmd("ρ", "rho"), cmd("σ", "sigma"), cmd("τ", "tau"),
            cmd("φ", "phi"), cmd("ω", "omega"), cmd("Γ", "Gamma"), cmd("Δ", "Delta"),
            cmd("Θ", "Theta"), cmd("Λ", "Lambda"), cmd("Σ", "Sigma"), cmd("Ω", "Omega"),
        ),
        SymbolCategory.Operators to listOf(
            MathSymbol("+", "+"), MathSymbol("−", "-"), cmd("×", "times"), cmd("÷", "div"),
            cmd("±", "pm"), cmd("·", "cdot"), MathSymbol("a/b", "\\frac{}{}"), MathSymbol("√", "\\sqrt{}"),
            MathSymbol("xⁿ", "^{}"), MathSymbol("xₙ", "_{}"), MathSymbol("( )", "\\left( \\right)"), cmd("∘", "circ"),
        ),
        SymbolCategory.Calculus to listOf(
            cmd("∫", "int"), cmd("∬", "iint"), cmd("∮", "oint"), cmd("∂", "partial"),
            cmd("∇", "nabla"), cmd("∑", "sum"), cmd("∏", "prod"), cmd("∞", "infty"),
            MathSymbol("lim", "\\lim_{x \\to }"), MathSymbol("d/dx", "\\frac{d}{dx}"), cmd("′", "prime"), MathSymbol("dx", "\\,dx"),
        ),
        SymbolCategory.Relations to listOf(
            MathSymbol("=", "="), cmd("≠", "neq"), cmd("≈", "approx"), cmd("≡", "equiv"),
            MathSymbol("<", "<"), MathSymbol(">", ">"), cmd("≤", "leq"), cmd("≥", "geq"),
            cmd("∝", "propto"), cmd("∼", "sim"), cmd("≅", "cong"), cmd("⊥", "perp"),
        ),
        SymbolCategory.Arrows to listOf(
            cmd("→", "to"), cmd("←", "leftarrow"), cmd("↔", "leftrightarrow"), cmd("⇒", "Rightarrow"),
            cmd("⇐", "Leftarrow"), cmd("⇔", "Leftrightarrow"), cmd("↑", "uparrow"), cmd("↓", "downarrow"),
            cmd("↦", "mapsto"), cmd("⇌", "rightleftharpoons"),
        ),
        SymbolCategory.Sets to listOf(
            cmd("∈", "in"), cmd("∉", "notin"), cmd("⊂", "subset"), cmd("⊆", "subseteq"),
            cmd("∪", "cup"), cmd("∩", "cap"), cmd("∅", "emptyset"), cmd("∀", "forall"),
            cmd("∃", "exists"), MathSymbol("ℝ", "\\mathbb{R}"), MathSymbol("ℕ", "\\mathbb{N}"), MathSymbol("ℤ", "\\mathbb{Z}"),
        ),
    )

    /** Command name → display glyph, used for plain-text previews and canvas rendering. */
    val glyphs: Map<String, String> = buildMap {
        byCategory.values.flatten()
            .filter { it.latex.startsWith("\\") && it.latex.trimEnd().drop(1).all(Char::isLetter) }
            .forEach { put(it.latex.trim().drop(1), it.label) }
        put("cdot", "·"); put("ldots", "…"); put("cdots", "⋯"); put("prime", "′")
        put("left", ""); put("right", ""); put("quad", "  "); put("sin", "sin"); put("cos", "cos")
        put("tan", "tan"); put("log", "log"); put("ln", "ln"); put("lim", "lim"); put("exp", "exp")
    }
}
