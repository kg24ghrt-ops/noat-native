# Math palette — jlatexmath-android 0.2.0 capability audit

App version: **1.16.0** (root `CHANGELOG.md`). Math typesetting goes through
`ru.noties:jlatexmath-android:0.2.0` (GPL v2, see docs/THIRD_PARTY.md) via
`dev.paperlab.noatnative.math.MathEngine` — the only class that touches the
library. Since 1.16.0, `mathnormal` (Latin letters/numerals) typesets in the
bundled handwriting-style TeX Gyre Chorus via a same-path asset override of
`DefaultTeXFont.xml`; Greek glyphs keep the default cmmi10 metrics (Chorus has
no Greek coverage). All math sources and tests now live in
`dev.paperlab.noatnative.math`; the worked-steps solver lives in
`dev.paperlab.noatnative.math.solver` (pure Kotlin; the numeric backends —
Laguerre/Brent — call Apache Commons Math 3, see docs/THIRD_PARTY.md).

## Audit method

A command counts as supported if its name appears in ANY of the four
registration places of jlatexmath-android v0.2.0
(`jlatexmath/src/main/java/org/scilab/forge/jlatexmath/`):

| Place | What was grepped | Unique names |
|-------|------------------|--------------|
| `PredefinedCommands.java` | `Commands.put("...")` | 284 |
| `PredefMacros.java` | `addNewCommand(...)` / `addNewEnvironment(...)` | 35 commands + 23 environments |
| `PredefinedTeXFormulas.java` | `predefinedTeXFormulasAsString.put("...")` | 125 predefined names |
| `assets/.../TeXSymbols.xml` | `name="..."` | 621 symbol names |

After de-duplication (environment entries written `name@@env` in
`PredefinedCommands` are normalized to `name`) the verified universe contains
**1047 commands**. The flat list (no backslash, one per line) lives at
`app/src/test/resources/verified_commands.txt`.

## Verified facts (not re-searched)

- `\cancel`, `\bcancel`, `\xcancel` do NOT exist in v0.2.0 and are left out.
- `\longdiv`, `\boxed`, `\dfrac`, `\cfrac`, `\binom`, `\cong`, `\degree` and the
  environments (array, tabular, matrix variants, cases, align, aligned, eqnarray,
  split, multline, gather, hline, multicolumn) DO exist.
- Math-mode Greek letters are in the base fonts: the Greek/cyrillic font
  artifacts are intentionally NOT added (licensing). Myanmar digits/text are not
  in the math fonts and are not supported.

## Palette entries per category

Each symbol/template has exactly one primary category; categories with no
verified entries are dropped. Counts are exact (no "~"). Total: **208 entries**.

| # | Category | Entries |
|---|----------|---------|
| 1 | Numbers (K-2) | 20 |
| 2 | Arithmetic (3-5) | 10 |
| 3 | Fractions and ratio (6-8) | 13 |
| 4 | Geometry | 13 |
| 5 | Algebra | 9 |
| 6 | Functions | 17 |
| 7 | Calculus | 12 |
| 8 | Sets and logic | 13 |
| 9 | Greek (lower and upper) | 55 |
| 10 | Arrows | 22 |
| 11 | Accents | 8 |
| 12 | Auto-sized delimiters | 4 |
| 13 | Over/under braces | 2 |
| 14 | \overset / \underset | 2 |
| 15 | Matrices and determinants | 5 |
| 16 | Probability and statistics | 3 |

### 1. Numbers (K-2) — 20

plus, minus, times, div, equals, less than, greater than, less-or-equal,
greater-or-equal, not equal, empty box (`\square`), one half, one quarter,
three quarters, dot, percent, euro, yen, dollar, text (units).

Commands: plus, minus, times, div, equals, lt, gt, leq, geq, neq, square,
cdot, text (plus control symbols `\%`, `\euro`, `\yen`, `\$`).

### 2. Arithmetic (3-5) — 10

Column addition, column subtraction, column multiplication (array with
`\hline` above the result), long division (`\longdiv`), mixed number, decimal
point, repeating decimal (`\overline`), approximately (`\approx`), power
(`^{}`), square (`^{2}`).

Commands: longdiv, overline, approx (+ array scaffolding `\begin`/`\end`/`\hline`).

### 3. Fractions and ratio (6-8) — 13

Fraction (`\frac`), display fraction (`\dfrac`), ratio, square root
(`\sqrt`), subscript (`_{}`), absolute value (`\vert`), plus-minus (`\pm`),
number sets `\mathbb{N}`, `\mathbb{Z}`, `\mathbb{Q}`, `\mathbb{R}`, `\mathbb{C}`,
simple equation.

Commands: frac, ddfrac, sqrt, pm, vert, mathbb (+ relational `:` and `=`).

### 4. Geometry — 13

Angle (`\angle`), triangle (`\triangle`), perpendicular (`\perp`),
parallel (`\parallel`), congruent (`\cong`), similar (`\sim`), degree
(`\degree` = `^\circ`), arc (`\widehat`), vector (`\overrightarrow`), pi
(`\pi`), area of circle (`A=\pi r^{2}`), circumference (`C=2\pi r`),
Pythagoras (`a^{2}+b^{2}=c^{2}`).

Commands: angle, triangle, perp, parallel, cong, sim, degree, widehat,
overrightarrow, pi.

### 5. Algebra — 9

Systems (`\begin{cases}`), aligned (`\begin{aligned}`), sequence (`a_{}`),
binomial coefficient... wait — binomial is categorized under Probability and
statistics. Algebra: cases, aligned, sequence, factorial (`!`), floor
(`\lfloor`), ceiling (`\lceil`), mod (`\pmod`), lcm (`\operatorname{lcm}`).

Commands: cases, aligned, lfloor, rfloor, lceil, rceil, pmod, mod,
operatorname.

### 6. Functions — 17

sin, cos, tan, arcsin, arccos, arctan, sinh, cosh, tanh, log, ln, exp, min,
max, gcd, lcm (`\operatorname{lcm}`), f(x).

Commands: sin, cos, tan, arcsin, arccos, arctan, sinh, cosh, tanh, log, ln,
exp, min, max, gcd, operatorname.

### 7. Calculus — 12

Integral (`\int`), definite integral (`\int_{}^{}`), double integral
(`\iint`), triple integral (`\iiint`), closed integral (`\oint`), sum
(`\sum_{}^{}`), product (`\prod_{}^{}`), limit (`\lim_{}`), derivative
(`\frac{d}{dx}`), partial (`\partial`), nabla (`\nabla`), infinity
(`\infty`).

Commands: int, iint, iiint, oint, sum, prod, lim, frac, partial, nabla,
infty.

### 8. Sets and logic — 13

Union (`\cup`), intersection (`\cap`), subset (`\subset`), subset or equal
(`\subseteq`), element of (`\in`), not element of (`\notin`), empty set
(`\emptyset`), for all (`\forall`), exists (`\exists`), implies (`\implies`),
iff (`\iff`), not (`\lnot`), therefore (`\therefore`).

Commands: cup, cap, subset,subseteq, in, notin, emptyset, forall, exists,
implies, iff, lnot, therefore.

### 9. Greek (lower and upper) — 55

Lower: alpha, beta, gamma, delta, epsilon, zeta, eta, theta, iota, kappa,
lambda, mu, nu, xi, omicron, pi, rho, sigma, tau, upsilon, phi, chi, psi,
omega.
Upper: Alpha, Beta, Gamma, Delta, Epsilon, Zeta, Eta, Theta, Iota, Kappa,
Lambda, Mu, Nu, Xi, Omicron, Pi, Rho, Sigma, Tau, Upsilon, Phi, Chi, Psi,
Omega.
Variants: varepsilon, vartheta, varpi, varrho, varsigma, varphi, varkappa.

### 10. Arrows — 22

to, rightarrow, leftarrow, leftrightarrow, Rightarrow, Leftarrow, Leftrightarrow,
mapsto, longmapsto, longrightarrow, longleftarrow, longleftrightarrow, uparrow,
downarrow, Uparrow, Downarrow, Updownarrow, hookrightarrow, hookleftarrow,
twoheadrightarrow, twoheadleftarrow, rightleftharpoons.

### 11. Accents — 8

\hat{}, \bar{}, \tilde{}, \vec{}, \dot{}, \ddot{}, \widehat{}, \widetilde{}.

### 12. Auto-sized delimiters — 4

\left( \right), \left[ \right], \left\{ \right\}, \left\langle \right\rangle.

### 13. Over/under braces — 2

\overbrace{}, \underbrace{}.

### 14. \overset / \underset — 2

\overset{}{}, \underset{}{}.

### 15. Matrices and determinants — 5

matrix, pmatrix, bmatrix, vmatrix, smallmatrix.

### 16. Probability and statistics — 3

Binomial coefficient (`\binom`), probability (`\Pr`), mean bar (`\bar{x}`).

Commands: binom, Pr, bar.

## Deliberately out of scope

- `\cancel`, `\bcancel`, `\xcancel`: not in v0.2.0.
- Greek/cyrillic font artifacts: not added (licensing); base-font Greek letters
  are covered above.
- Myanmar digits/text: not in the math fonts, not supported.

## Tests

- `app/src/test/resources/verified_commands.txt` — the flat verified list.
- JVM unit tests assert every palette entry uses only verified commands, and
  validate caret placement and selection wrapping for every template.
