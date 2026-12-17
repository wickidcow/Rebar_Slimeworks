package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * CI-only access to internal classes in the installed production plugin.
 * Matching package names do not grant access across Paper plugin classloaders.
 * No production classes are copied into the native-test plugin or made public.
 */
final class ProductionInternals {
    private static final ClassLoader LOADER = SlimeworksItems.class.getClassLoader();

    private ProductionInternals() {}

    static Class<?> type(String simpleName) {
        if (LOADER == ProductionInternals.class.getClassLoader())
            throw new AssertionError("Native checks must run in a separate plugin classloader");
        try {
            Class<?> type = Class.forName("com.wickidcow.slimeworks." + simpleName, false, LOADER);
            requireProductionClass(type);
            return type;
        } catch (ClassNotFoundException missing) {
            throw new AssertionError("Missing production internal: " + simpleName, missing);
        }
    }

    static Object construct(Class<?> owner, Class<?>[] parameters, Object... arguments) {
        requireProductionClass(owner);
        try {
            var constructor = owner.getDeclaredConstructor(parameters);
            if (!constructor.trySetAccessible())
                throw new AssertionError("Cannot inspect production constructor: " + owner.getName());
            return constructor.newInstance(arguments);
        } catch (InvocationTargetException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new AssertionError("Production constructor failed: " + owner.getName(), cause);
        } catch (ReflectiveOperationException mismatch) {
            throw new AssertionError("Production constructor unavailable: " + owner.getName(), mismatch);
        }
    }

    static Object invokeStatic(Class<?> owner, String name, Class<?>[] parameters, Object... arguments) {
        return invokeDeclared(owner, null, name, parameters, arguments);
    }

    static Object invoke(Object target, String name, Class<?>[] parameters, Object... arguments) {
        return invokeDeclared(target.getClass(), target, name, parameters, arguments);
    }

    private static Object invokeDeclared(Class<?> owner, Object target, String name,
                                         Class<?>[] parameters, Object[] arguments) {
        requireProductionClass(owner);
        try {
            Method method = owner.getDeclaredMethod(name, parameters);
            if (!method.trySetAccessible())
                throw new AssertionError("Cannot inspect production method: " + owner.getName() + "." + name);
            return method.invoke(target, arguments);
        } catch (InvocationTargetException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new AssertionError("Production method failed: " + owner.getName() + "." + name, cause);
        } catch (ReflectiveOperationException mismatch) {
            throw new AssertionError("Production method unavailable: " + owner.getName() + "." + name, mismatch);
        }
    }

    private static void requireProductionClass(Class<?> type) {
        if (type.getClassLoader() != LOADER)
            throw new AssertionError("Expected the installed production class: " + type.getName());
    }
}
