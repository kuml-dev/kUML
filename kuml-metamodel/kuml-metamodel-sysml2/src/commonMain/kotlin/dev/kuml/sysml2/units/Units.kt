package dev.kuml.sysml2.units

import kotlinx.serialization.Serializable

/**
 * Typed SI / engineering unit for attribute values — the V2.0.3 MVP slice
 * of the SysML 2 ISQ ("International System of Quantities") library.
 *
 * Concrete syntax in the DSL: `1500[kg]`, `120[km / h]`, `100[kW]`,
 * `60[kWh]`. The brackets are SysML 2 concrete syntax for unit
 * annotations; we mirror them via the [UnitValue.toSpecForm] form so
 * round-trips through the model serialisation stay readable.
 *
 * **MVP scope**: a curated short list of automotive-relevant units —
 * exactly the set the V2.0-roadmap calls out for the `example-automotive`
 * showcase. The full ISQ catalogue (and unit composition, e.g. derive
 * `N·m` from `kg`/`m`/`s²`) is V2.x.
 */
@Serializable
public data class Unit(
    /** SysML 2 unit symbol — `"kg"`, `"m"`, `"km/h"`, `"kW"`, … */
    val symbol: String,
    /** Spelled-out unit name — `"kilogram"`, `"metre"`, `"kilowatt"`. */
    val longName: String,
    /** Physical quantity family — `"Mass"`, `"Length"`, `"Power"`, … */
    val quantityKind: String,
) {
    override fun toString(): String = symbol

    public companion object {
        /** Mass — kg, the SI base unit. */
        public val KILOGRAM: Unit = Unit(symbol = "kg", longName = "kilogram", quantityKind = "Mass")

        /** Length — m. */
        public val METRE: Unit = Unit(symbol = "m", longName = "metre", quantityKind = "Length")

        /** Time — s. */
        public val SECOND: Unit = Unit(symbol = "s", longName = "second", quantityKind = "Time")

        /** Speed — km/h, the automotive-friendly form (m/s is V2.x). */
        public val KMPH: Unit = Unit(symbol = "km/h", longName = "kilometres per hour", quantityKind = "Speed")

        /** Power — kW. */
        public val KILOWATT: Unit = Unit(symbol = "kW", longName = "kilowatt", quantityKind = "Power")

        /** Energy — kWh, the battery-pack-friendly unit. */
        public val KILOWATT_HOUR: Unit = Unit(symbol = "kWh", longName = "kilowatt-hour", quantityKind = "Energy")

        /** Electric potential — V. */
        public val VOLT: Unit = Unit(symbol = "V", longName = "volt", quantityKind = "Voltage")

        /** Electric current — A. */
        public val AMPERE: Unit = Unit(symbol = "A", longName = "ampere", quantityKind = "Current")

        /** Plane angle — deg (rad as a peer in V2.x). */
        public val DEGREE: Unit = Unit(symbol = "deg", longName = "degree", quantityKind = "Angle")

        /** Pressure — Pa (wave 2E-b). */
        public val PASCAL: Unit = Unit(symbol = "Pa", longName = "pascal", quantityKind = "Pressure")

        /** Temperature — °C (wave 2E-b). */
        public val CELSIUS: Unit = Unit(symbol = "°C", longName = "degree Celsius", quantityKind = "Temperature")

        /** Electric current — mA (wave 2E-b). */
        public val MILLIAMPERE: Unit = Unit(symbol = "mA", longName = "milliampere", quantityKind = "Current")

        /** All MVP units, in a curated order — handy for tests and tab completion. */
        public val ALL: List<Unit> =
            listOf(
                KILOGRAM,
                METRE,
                SECOND,
                KMPH,
                KILOWATT,
                KILOWATT_HOUR,
                VOLT,
                AMPERE,
                DEGREE,
                PASCAL,
                CELSIUS,
                MILLIAMPERE,
            )
    }
}

/**
 * A typed numeric literal with an attached [Unit] — i.e. the value-side of
 * a SysML 2 attribute default like `mass = 1500[kg]`. Round-trips through
 * [toSpecForm] for serialisation parity with SysML 2 textual notation.
 */
@Serializable
public data class UnitValue(
    val value: Double,
    val unit: Unit,
) {
    /** SysML 2 concrete-syntax form, e.g. `1500.0[kg]`. */
    public fun toSpecForm(): String = "$value[${unit.symbol}]"

    override fun toString(): String = toSpecForm()
}

/**
 * Sugar: `1500.kg` / `120.kmph` / `100.kW` — turns a numeric literal into a
 * [UnitValue] without the user having to type `UnitValue(1500.0, Unit.KILOGRAM)`.
 *
 * The naming mirrors the unit's identifier so IDE completion (`1500.<TAB>`)
 * surfaces the available units alphabetically. Helpers are extensions on
 * `Number` so both `Int` and `Double` literals work.
 */
public val Number.kg: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.KILOGRAM)
public val Number.m: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.METRE)
public val Number.s: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.SECOND)
public val Number.kmph: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.KMPH)
public val Number.kW: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.KILOWATT)
public val Number.kWh: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.KILOWATT_HOUR)
public val Number.V: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.VOLT)
public val Number.A: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.AMPERE)
public val Number.deg: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.DEGREE)
public val Number.Pa: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.PASCAL)
public val Number.mA: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.MILLIAMPERE)

/** `21.degC` — the identifier has no degree sign; the unit symbol is `°C`. */
public val Number.degC: UnitValue get() = UnitValue(value = toDouble(), unit = Unit.CELSIUS)
