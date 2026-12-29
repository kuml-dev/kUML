package dev.kuml.plugin.loader.permission

import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginPermission
import dev.kuml.plugin.loader.error.PluginPermissionDeniedException

/**
 * Checks plugin permission declarations. A helper for host applications; nothing in kUML calls it.
 *
 * **Important (S1):** declared permissions are displayed and stored, but not enforced at runtime.
 * Plugin code runs with the full rights of the kUML process. The signature check at install time is
 * the only trust gate, and plugins already present in the plugin directory are loaded without one.
 */
public object PluginPermissionEnforcer {
    /**
     * Verifies that [plugin] has declared [permission].
     *
     * @throws PluginPermissionDeniedException if the permission is not declared
     */
    @Throws(PluginPermissionDeniedException::class)
    public fun require(
        plugin: KumlPlugin,
        permission: PluginPermission,
    ) {
        if (permission !in plugin.descriptor.requiredPermissions) {
            throw PluginPermissionDeniedException(pluginId = plugin.descriptor.id, requiredPermission = permission)
        }
    }

    /**
     * Returns true if [plugin] has declared [permission].
     */
    public fun has(
        plugin: KumlPlugin,
        permission: PluginPermission,
    ): Boolean = permission in plugin.descriptor.requiredPermissions

    /**
     * Wraps [block] with a permission check.
     * [block] is only invoked if [plugin] has declared [permission].
     */
    public fun <T> withPermission(
        plugin: KumlPlugin,
        permission: PluginPermission,
        block: () -> T,
    ): T {
        require(plugin = plugin, permission = permission)
        return block()
    }
}
