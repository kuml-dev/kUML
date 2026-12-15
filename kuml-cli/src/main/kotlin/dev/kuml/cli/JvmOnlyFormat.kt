package dev.kuml.cli

import com.github.ajalt.clikt.core.ProgramResult
import java.lang.reflect.InvocationTargetException

/**
 * Shared handling for CLI formats that live in JVM-only modules and are therefore reached via
 * reflection (`xmi`, `profile-uml` → `kuml-io-emf` (for `xmi`: the Eclipse dialect); `arxml` → `kuml-io-arxml`; `chain-evm` →
 * `kuml-runtime-chain-evm`).
 *
 * All JVM distributions (installDist/distTar, runtime zip, Docker, jpackage installers and the
 * `-all.jar`) ship these modules (UML-0058). They are only absent in the experimental GraalVM
 * native image, in a build made with `-Pkuml.noJvmOnlyIo=true`, or on a broken classpath.
 */
internal object JvmOnlyFormat {
    /** True when running inside a GraalVM native image. */
    fun isNativeImage(): Boolean = System.getProperty("org.graalvm.nativeimage.imagecode") != null

    /** Builds the user-facing message for a format whose JVM-only module is not loadable. */
    fun message(
        format: String,
        module: String,
        nativeImage: Boolean,
    ): String =
        if (nativeImage) {
            "$format is not available in the native-image variant of kUML (EMF/JDOM are JVM-only). " +
                "Use a JVM distribution (Homebrew/installer package, kuml-runtime zip, or kuml-cli-<version>-all.jar)."
        } else {
            "$format support (module $module) is missing from this kUML installation's classpath. " +
                "Reinstall a standard JVM distribution; if you build from source, do not use -Pkuml.noJvmOnlyIo=true."
        }

    /**
     * Reports that [format] cannot be used and terminates with [ExitCodes.FORMAT_NOT_AVAILABLE].
     * The message goes to stderr — stdout stays the data channel.
     */
    fun unavailable(
        format: String,
        module: String,
        nativeImage: Boolean = isNativeImage(),
        err: (String) -> Unit = { System.err.println(it) },
    ): Nothing {
        err(message(format = format, module = module, nativeImage = nativeImage))
        throw ProgramResult(ExitCodes.FORMAT_NOT_AVAILABLE)
    }

    /**
     * Runs [block] (reflective load/instantiate/invoke) and converts a missing class
     * ([ClassNotFoundException], [NoClassDefFoundError], also wrapped in an
     * [InvocationTargetException]) into [unavailable]. Every other failure propagates unchanged.
     */
    inline fun <T> guard(
        format: String,
        module: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (_: ClassNotFoundException) {
            unavailable(format = format, module = module)
        } catch (_: NoClassDefFoundError) {
            unavailable(format = format, module = module)
        } catch (e: InvocationTargetException) {
            val cause = e.cause
            if (cause is ClassNotFoundException || cause is NoClassDefFoundError) {
                unavailable(format = format, module = module)
            }
            throw e
        }
}
