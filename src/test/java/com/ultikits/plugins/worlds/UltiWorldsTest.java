package com.ultikits.plugins.worlds;

import com.ultikits.ultitools.abstracts.UltiToolsPlugin;

import org.junit.jupiter.api.*;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.*;

/**
 * Tests for UltiWorlds main plugin class.
 *
 * @author wisdomme
 * @version 2.0.0
 */
@DisplayName("UltiWorlds Main Class Tests")
class UltiWorldsTest {

    @Nested
    @DisplayName("Plugin Lifecycle")
    class PluginLifecycle {

        @Test
        @DisplayName("registerSelf should return true")
        void registerSelf() throws Exception {
            UltiWorldsTestHelper.setUp();
            try {
                var plugin = org.mockito.Mockito.mock(UltiWorlds.class);
                var logger = UltiWorldsTestHelper.getMockLogger();
                org.mockito.Mockito.when(plugin.getLogger()).thenReturn(logger);
                org.mockito.Mockito.when(plugin.getBeanRegistry())
                        .thenReturn(org.mockito.Mockito.mock(com.ultikits.ultitools.context.BeanRegistry.class));
                org.mockito.Mockito.when(plugin.registerSelf()).thenCallRealMethod();
                UltiWorldsTestHelper.setField(plugin, "messages", UltiWorldsTestHelper.messages());
                assertThat(plugin.registerSelf()).isTrue();
                org.mockito.Mockito.verify(logger).info("UltiWorlds has been enabled!");
            } finally {
                UltiWorldsTestHelper.tearDown();
            }
        }
    }

    @Nested
    @DisplayName("Lifecycle contract (UltiKits/UltiWorlds#27)")
    class LifecycleContract {

        @Test
        @DisplayName("declares neither framework template method: unload and reload are UltiToolsPlugin's final methods")
        void declaresNoTemplateMethodOverride() {
            // Control: the reflection really reads this class's own methods, so an empty result
            // below cannot pass vacuously.
            assertThat(Arrays.stream(UltiWorlds.class.getDeclaredMethods()).map(Method::getName))
                .contains("registerSelf", "onReload");
            for (Method method : UltiWorlds.class.getDeclaredMethods()) {
                assertThat(method.getName())
                    .as("UltiWorlds must not declare %s", method)
                    .isNotIn("unregisterSelf", "reloadSelf");
            }
        }

        @Test
        @DisplayName("declares no onUnregister() hook: the log-only override was deleted, not renamed")
        void declaresNoLifecycleHook() {
            // UltiWorlds gained reload work -- the removed-key warning, whose behaviour test is
            // RemovedConfigKeysTest#moduleRunsTheCheckOnEnableAndReload -- so onReload() left this
            // assertion in the same change. When it gains unload work, do the same for onUnregister.
            for (Method method : UltiWorlds.class.getDeclaredMethods()) {
                assertThat(method.getName())
                    .as("UltiWorlds has no unload work of its own, so must not declare %s", method)
                    .isNotEqualTo("onUnregister");
            }
        }

        @Test
        @DisplayName("unregisterSelf and reloadSelf resolve to UltiToolsPlugin's final methods")
        void templateMethodsResolveToFrameworkFinalMethods() throws Exception {
            for (String name : new String[] {"unregisterSelf", "reloadSelf"}) {
                Method method = UltiWorlds.class.getMethod(name);
                assertThat(method.getDeclaringClass())
                    .as("%s must be inherited from the framework", name)
                    .isEqualTo(UltiToolsPlugin.class);
                assertThat(Modifier.isFinal(method.getModifiers()))
                    .as("%s must be final in the framework", name)
                    .isTrue();
            }
        }
    }

    @Nested
    @DisplayName("Plugin Metadata")
    class PluginMetadata {

        @Test
        @DisplayName("packages English and Chinese catalogues")
        void catalogues() {
            assertThat(UltiWorlds.class.getResource("/messages/en.yml")).isNotNull();
            assertThat(UltiWorlds.class.getResource("/messages/zh.yml")).isNotNull();
        }
    }

    @Nested
    @DisplayName("Annotation Tests")
    class AnnotationTests {

        @Test
        @DisplayName("should have @UltiToolsModule annotation")
        void shouldHaveModuleAnnotation() {
            assertThat(UltiWorlds.class.isAnnotationPresent(
                com.ultikits.ultitools.annotations.UltiToolsModule.class
            )).isTrue();
        }

        @Test
        @DisplayName("should scan correct packages")
        void shouldScanCorrectPackages() {
            com.ultikits.ultitools.annotations.UltiToolsModule annotation =
                UltiWorlds.class.getAnnotation(
                    com.ultikits.ultitools.annotations.UltiToolsModule.class
                );

            assertThat(annotation.scanBasePackages()).contains("com.ultikits.plugins.worlds");
        }
    }
}
