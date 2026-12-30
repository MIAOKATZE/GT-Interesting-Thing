// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.testutil;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import sun.misc.Unsafe;

/**
 * Shared reflection and {@link Unsafe} test utility for pure-JVM regression suites.
 */
public final class ReflectTestHelper {

    private static final Unsafe UNSAFE = resolveUnsafe();

    private ReflectTestHelper() {}

    private static Unsafe resolveUnsafe() {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (Unsafe) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to access sun.misc.Unsafe", e);
        }
    }

    public static Unsafe unsafe() {
        return UNSAFE;
    }

    @SuppressWarnings("unchecked")
    public static <T> T allocate(Class<T> type) {
        try {
            return (T) UNSAFE.allocateInstance(type);
        } catch (InstantiationException e) {
            throw new AssertionError("Failed to allocate " + type.getName(), e);
        }
    }

    public static Field field(Class<?> owner, String name) {
        for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new AssertionError("Field not found: " + owner.getName() + "#" + name);
    }

    public static Object get(Object owner, String name) {
        Class<?> type = owner instanceof Class<?> ? (Class<?>) owner : owner.getClass();
        return get(type, owner instanceof Class<?> ? null : owner, name);
    }

    public static Object get(Class<?> owner, Object target, String name) {
        try {
            return field(owner, name).get(target);
        } catch (IllegalAccessException e) {
            throw new AssertionError("Failed to read " + owner.getName() + "#" + name, e);
        }
    }

    public static void set(Object owner, String name, Object value) {
        Class<?> type = owner instanceof Class<?> ? (Class<?>) owner : owner.getClass();
        set(type, owner instanceof Class<?> ? null : owner, name, value);
    }

    public static void set(Class<?> owner, Object target, String name, Object value) {
        try {
            field(owner, name).set(target, value);
        } catch (IllegalAccessException e) {
            throw new AssertionError("Failed to write " + owner.getName() + "#" + name, e);
        }
    }

    public static Method method(Class<?> owner, String name, Class<?>... parameterTypes) {
        for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, parameterTypes);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        throw new AssertionError("Method not found: " + owner.getName() + "#" + name);
    }

    public static <T> Constructor<T> constructor(Class<T> owner, Class<?>... parameterTypes) {
        try {
            Constructor<T> ctor = owner.getDeclaredConstructor(parameterTypes);
            ctor.setAccessible(true);
            return ctor;
        } catch (NoSuchMethodException e) {
            throw new AssertionError("Constructor not found: " + owner.getName(), e);
        }
    }
}
