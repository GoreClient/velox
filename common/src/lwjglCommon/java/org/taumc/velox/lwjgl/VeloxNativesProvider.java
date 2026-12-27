package org.taumc.velox.lwjgl;

/**
 * Picks the LWJGL 3 or LWJGL 2 implementation of {@link VeloxNatives}, the same way Celeritas'
 * {@code LWJGLServiceProvider} picks its service. Velox, 2026-12-17.
 */
final class VeloxNativesProvider {
    private VeloxNativesProvider() {
    }

    static VeloxNatives create() {
        String impl;

        try {
            // Pylon supplies its SDL function provider only after Display.create. A probe must never initialize GL.
            Class.forName("org.lwjgl.opengl.GL11C", false, VeloxNativesProvider.class.getClassLoader());
            impl = "org.taumc.velox.lwjgl.lwjgl3.Lwjgl3VeloxNatives";
        } catch (ClassNotFoundException e) {
            impl = "org.taumc.velox.lwjgl.lwjgl2.Lwjgl2VeloxNatives";
        }

        try {
            return (VeloxNatives) Class.forName(impl).getDeclaredMethod("create").invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            return new Unsupported();
        }
    }

    /** Used when neither implementation loads (no LWJGL on the classpath, e.g. in unit tests). */
    static final class Unsupported implements VeloxNatives {
        @Override
        public boolean hasTimestampQueries() {
            return false;
        }

        @Override
        public void queryTimestamp(int id) {
        }

        @Override
        public boolean isQueryResultAvailable(int id) {
            return false;
        }

        @Override
        public long getQueryResult64(int id) {
            return 0L;
        }
    }
}
