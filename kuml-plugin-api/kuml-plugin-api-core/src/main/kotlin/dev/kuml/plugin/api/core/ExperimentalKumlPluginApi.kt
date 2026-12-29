package dev.kuml.plugin.api.core

/**
 * Marks kUML plugin API that is experimental and may change in any minor release.
 *
 * It currently marks, through [SubclassOptInRequired], the implementation of these plugin SPIs:
 * `KumlCodegenPlugin`, `KumlReversePlugin` and `KumlRendererPlugin`. Only implementing them needs an opt-in;
 * calling them or checking `is` does not.
 *
 * Signatures, types and behaviour of the marked SPIs may change without a deprecation cycle.
 *
 * Opt in on the implementing class:
 * ```kotlin
 * @OptIn(ExperimentalKumlPluginApi::class)
 * public class MyCodegenPlugin : KumlCodegenPlugin
 * ```
 *
 * The level is a warning, so existing plugin sources keep compiling (unless the build treats warnings as errors).
 * The scope and stability of the plugin API are defined in ADR-0018.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.WARNING,
    message =
        "This is experimental kUML plugin API and may change in any minor release. " +
            "Acknowledge it with @OptIn(ExperimentalKumlPluginApi::class).",
)
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.TYPEALIAS,
)
@MustBeDocumented
public annotation class ExperimentalKumlPluginApi
