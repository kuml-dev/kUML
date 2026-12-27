package dev.kuml.ui

/** Spacing and padding scale (tokens only, no theme values). */
public enum class Spacing { None, Xs, S, M, L, Xl }

/** Scale for fixed widths and heights; independent of [Spacing]. Not an AWT type. */
public enum class Dimension { Xs, S, M, L, Xl }

/** Cross-axis alignment of children in a column/row-like container. */
public enum class CrossAlign { Start, Center, End, Stretch }

/** Main-axis arrangement of children. */
public enum class MainArrange { Start, Center, End, SpaceBetween }

/** Alignment of overlapping children inside a box. */
public enum class BoxAlign { TopStart, Top, TopEnd, Start, Center, End, BottomStart, Bottom, BottomEnd }

/** Horizontal alignment of a collection column. */
public enum class HAlign { Start, Center, End }

/** Aspect ratio of images and placeholders. */
public enum class AspectRatio { Square, R4x3, R16x9 }

/** Target device class of a screen. */
public enum class Device { Desktop, Phone }

/** Kind (landmark) of a screen region. */
public enum class RegionKind { Header, Content, Footer, Navigation }

/** Canonical rank of a region kind: Header 0, Navigation 1, Content 2, Footer 3 (the one source of the order). */
public fun RegionKind.canonicalRank(): Int =
    when (this) {
        RegionKind.Header -> 0
        RegionKind.Navigation -> 1
        RegionKind.Content -> 2
        RegionKind.Footer -> 3
    }

/** Text styles. There are deliberately no heading styles. */
public enum class TypeStyle { Body, Caption }

/** What a placeholder stands in for. */
public enum class PlaceholderKind { Image, Chart, Map }

/** Severity of a notice. */
public enum class Severity { Info, Success, Warning, Error }

/** Trend direction of a stat. */
public enum class Trend { Up, Down, Flat }

/** Intent of an action. There is deliberately no navigate intent. */
public enum class ActionIntent { Primary, Secondary, Destructive }

/** Visual emphasis of an action. */
public enum class ActionEmphasis { Button, Link }

/** Presentation of a collection. */
public enum class CollectionView { List, Table, Cards }

/** Row density of a collection. */
public enum class RowDensity { Compact, Regular }

/** Layout of a form. */
public enum class FormLayout { Stacked, Inline, TwoColumn }

/** Whether a form shows an error summary. */
public enum class ErrorSummary { None, Top }

/** Elevation of a card. */
public enum class Elevation { Flat, Raised }

/** Placement of dialog actions. */
public enum class DialogActions { End, Stretch }

/** Selection mode of a choice field. */
public enum class SelectionMode { Single, Multi }

/** Live-region politeness; `null` in [A11y.liveRegion] means off. */
public enum class LiveRegion { Polite, Assertive }

/** Accessibility roles. The mapping against ARIA 1.2 is still to be verified (ADR-0019, open point). */
public enum class A11yRole {
    Generic,
    Banner,
    Main,
    ContentInfo,
    Navigation,
    Region,
    Group,
    Form,
    Dialog,
    AlertDialog,
    Alert,
    Status,
    Note,
    Heading,
    Paragraph,
    Text,
    Img,
    Presentational,
    Separator,
    Button,
    Link,
    TextBox,
    SearchBox,
    SpinButton,
    Switch,
    ComboBox,
    ListBox,
    List,
    ListItem,
    Table,
    Row,
    Cell,
    ColumnHeader,
    TabList,
    Tab,
    TabPanel,
    DescriptionList,
    Term,
    Definition,
}
