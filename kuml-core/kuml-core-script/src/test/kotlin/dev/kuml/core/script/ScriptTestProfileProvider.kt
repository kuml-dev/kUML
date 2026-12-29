package dev.kuml.core.script

import dev.kuml.profile.KumlProfile
import dev.kuml.profile.KumlProfileProvider
import dev.kuml.profile.UmlMetaclass
import dev.kuml.profile.builder.profile

/** An "installed" profile, registered as a test service for [ScriptProfileResolutionTest]. */
internal class ScriptTestProfileProvider : KumlProfileProvider {
    override val profile: KumlProfile =
        profile(name = "ScriptTestProfile") {
            namespace = "dev.kuml.test.script.installed"
            stereotype(name = "Marker") { extends(metaclass = UmlMetaclass.Class) }
        }
}
