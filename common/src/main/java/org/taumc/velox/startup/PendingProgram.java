package org.taumc.velox.startup;

import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.Map;
import java.util.function.Function;

/**
 * A program whose compile and link have been started but not waited for, or one already loaded from the
 * {@link ProgramBinaryCache}. {@link #finish()} waits (if needed) and wraps it; {@link #isComplete()} asks the driver
 * without waiting where KHR/ARB_parallel_shader_compile allows. Render thread only.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class PendingProgram<T> implements ProgramPrecompiler.Pending<GlProgram<T>> {
    private final @Nullable GlProgram.Deferred deferred;
    private final int cachedProgram;
    private final Function<ShaderBindingContext, T> factory;
    private final @Nullable ProgramBinaryCache cache;
    private final @Nullable String cacheKey;
    private boolean done;

    private PendingProgram(@Nullable GlProgram.Deferred deferred, int cachedProgram, Function<ShaderBindingContext, T> factory,
                           @Nullable ProgramBinaryCache cache, @Nullable String cacheKey) {
        this.deferred = deferred;
        this.cachedProgram = cachedProgram;
        this.factory = factory;
        this.cache = cache;
        this.cacheKey = cacheKey;
    }

    /**
     * Starts building a vertex + fragment program: from the binary cache when it has this exact program, otherwise by
     * compiling and linking without waiting for either.
     *
     * @param attributes   attribute bindings to make before linking (name to index), in order
     * @param fragmentData fragment output bindings to make before linking (name to index), may be empty
     */
    public static <T> PendingProgram<T> start(String name, String vertexSource, String fragmentSource,
                                              Map<String, Integer> attributes, Map<String, Integer> fragmentData,
                                              Function<ShaderBindingContext, T> factory) {
        ProgramBinaryCache cache = ProgramBinaryCache.get();
        String key = null;

        if (cache != null) {
            key = cache.keyFor(new String[] { vertexSource, fragmentSource }, attributes, fragmentData);
            int program = cache.tryLoad(key);

            if (program != 0) {
                return new PendingProgram<>(null, program, factory, null, null);
            }
        }

        GlProgram.Builder builder = GlProgram.builder(name);
        builder.attachShader(GlShader.compileDeferred(ShaderType.VERTEX, name + ".vsh", vertexSource));
        builder.attachShader(GlShader.compileDeferred(ShaderType.FRAGMENT, name + ".fsh", fragmentSource));
        attributes.forEach((attribute, index) -> builder.bindAttribute(attribute, index));
        fragmentData.forEach((output, index) -> builder.bindFragmentData(output, index));

        if (cache != null) {
            cache.prepare(builder.handle());
        }

        return new PendingProgram<>(builder.linkDeferred(), 0, factory, cache, key);
    }

    /** True when {@link #finish()} won't wait (or when the driver can't say, see {@link VeloxNatives#isCompileComplete}). */
    @Override
    public boolean isComplete() {
        if (this.deferred == null) {
            return true;
        }

        return VeloxNatives.INSTANCE.isCompileComplete(this.deferred.handle(), true);
    }

    /**
     * Waits for the compile and link and wraps the program; saves it to the binary cache when that is on.
     *
     * @throws RuntimeException as {@link GlProgram.Deferred#finish} does, if a shader didn't compile or link
     */
    @Override
    public GlProgram<T> finish() {
        if (this.done) {
            throw new IllegalStateException("Program already finished");
        }

        this.done = true;

        if (this.deferred == null) {
            return GlProgram.fromLinked(this.cachedProgram, this.factory);
        }

        GlProgram<T> program = this.deferred.finish(this.factory);

        if (this.cache != null && this.cacheKey != null) {
            this.cache.store(this.cacheKey, program.handle());
        }

        return program;
    }

    /** Deletes a program that is no longer wanted, without waiting for it. */
    @Override
    public void delete() {
        if (this.done) {
            return;
        }

        this.done = true;

        if (this.deferred != null) {
            this.deferred.delete();
        } else {
            org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL.glDeleteProgram(this.cachedProgram);
        }
    }
}
