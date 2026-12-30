// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.latte;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** Exercise fresh copies of both sides, even if an earlier test already initialized a provider. */
class LatteOptionalGunLinkagePropertyTest {

    private static final String COMMON = "com.miaokatze.gtit.latte.", CLIENT = "com.miaokatze.gtit.client.latte.";
    private static final String STEAM = "com.miaokatze.gtsr.", FIREARM = "com.miaokatze.gttacz.",
        DOMINION = "com.miaokatze.monolithicdominion.";
    private static final URL MAIN = LatteWeapons.class.getProtectionDomain()
        .getCodeSource()
        .getLocation();

    private static final class Isolated extends URLClassLoader {

        final List<String> requests = new ArrayList<>();

        Isolated(URL... roots) {
            super(roots, LatteOptionalGunLinkagePropertyTest.class.getClassLoader());
        }

        @Override
        protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            // Never let the parent supply a hidden provider or the parent-loaded implementation under test.
            if (name.startsWith(STEAM) || name.startsWith(FIREARM) || name.startsWith(DOMINION)) requests.add(name);
            else if (!name.startsWith(COMMON) && !name.startsWith(CLIENT)) return super.loadClass(name, resolve);
            Class<?> type = findLoadedClass(name);
            if (type == null) type = findClass(name);
            if (resolve) resolveClass(type);
            return type;
        }

        Class<?> initialize(String name) throws Exception {
            Class<?> type = Class.forName(name, true, this);
            assertSame(this, type.getClassLoader(), name);
            type.getDeclaredConstructors();
            type.getDeclaredFields();
            type.getDeclaredMethods();
            return type;
        }

        void verifyPresence(String name, boolean present) throws Exception {
            if (present) assertSame(
                this,
                Class.forName(name, false, this)
                    .getClassLoader(),
                name);
            else assertThrows(ClassNotFoundException.class, () -> Class.forName(name, false, this), name);
        }
    }

    @Test
    void neitherProvider() throws Exception {
        check(null);
    }

    @Test
    void steamWithoutDominion() throws Exception {
        check("GT-Steam-Reborn");
    }

    @Test
    void dominionWithoutSteam() throws Exception {
        check("GT-Monolithic-Dominion");
    }

    private static void check(String sibling) throws Exception {
        URL[] roots = { MAIN };
        if (sibling != null) {
            Path classes = Paths.get("..", sibling, "build", "classes", "java", "main");
            assumeTrue(Files.isDirectory(classes), "Single-provider fixture requires " + classes);
            roots = new URL[] { MAIN, classes.toUri()
                .toURL() };
        }
        try (Isolated loader = new Isolated(roots)) {
            for (String name : new String[] { "LatteActor", "LatteSession", "LatteCombat", "LatteLoadout",
                "LatteCadence", "LatteFireLane", "LatteGuns", "LatteGuns$Api", "LatteDominion", "LatteDominion$Api",
                "LatteGunCycle", "LatteGunCycle$Native" }) loader.initialize(COMMON + name);
            Class<?> weapons = loader.initialize(COMMON + "LatteWeapons");
            weapons.getDeclaredConstructor()
                .newInstance();
            Method identify = weapons.getDeclaredMethod("identify", String.class);
            identify.setAccessible(true);
            assertEquals(
                "BOW",
                identify.invoke(null, "minecraft:bow")
                    .toString());
            for (String name : new String[] { "LatteMotion", "LatteBattlePose", "LatteBite", "LatteGunPose$Provider",
                "LatteGunSteam", "LatteGunDominion" }) loader.initialize(CLIENT + name);
            Method provider = loader.initialize(CLIENT + "LatteGunPose")
                .getDeclaredMethod("candidate", String.class);
            provider.setAccessible(true);
            assertNull(provider.invoke(null, "minecraft:bow"));
            assertTrue(loader.requests.isEmpty(), () -> "Eager optional lookups " + loader.requests);
            boolean steam = "GT-Steam-Reborn".equals(sibling);
            boolean dominion = "GT-Monolithic-Dominion".equals(sibling);
            loader.verifyPresence(STEAM + "common.weapons.WeaponKind", steam);
            loader.verifyPresence(STEAM + "client.weapons.PortableWeaponRenderer", steam);
            loader.verifyPresence(FIREARM + "GtTaczMod", dominion);
            loader.verifyPresence(FIREARM + "client.GunClientBridge", dominion);
            loader.verifyPresence(DOMINION + "combat.CombatDamage", dominion);
        }
    }

    @Test
    void noDirectProviderTypesEvenInsideUnexecutedMethods() throws Exception {
        // JVM types in class constants, descriptors and signatures use '/' whereas Class.forName uses '.'.
        for (String pack : new String[] { COMMON, CLIENT }) {
            Path root = Paths.get(MAIN.toURI())
                .resolve(pack.replace('.', '/'));
            try (Stream<Path> paths = Files.walk(root)) {
                int count = 0;
                for (Path path : (Iterable<Path>) paths.filter(
                    p -> p.toString()
                        .endsWith(".class"))::iterator) {
                    String bytes = new String(Files.readAllBytes(path), StandardCharsets.ISO_8859_1);
                    for (String type : new String[] { STEAM, FIREARM, DOMINION })
                        assertFalse(bytes.contains(type.replace('.', '/')), () -> path + " links " + type);
                    count++;
                }
                assertTrue(count > 0, pack);
            }
        }
    }
}
