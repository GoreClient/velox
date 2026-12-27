// Modified by Velox (a fork of Celeritas), 2026-12-17: optional precompiling of every program variant and a program binary cache (velox.precompileShaders, velox.programCache).
package org.embeddedt.embeddium.impl.render.chunk;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.shader.*;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.shader.*;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexLayout;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchGenerator;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.startup.PendingProgram;
import org.taumc.velox.startup.ProgramPrecompiler;
import org.taumc.velox.startup.VeloxShaderStartup;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public abstract class ShaderChunkRenderer implements ChunkRenderer {
    private static final Logger LOGGER = LogManager.getLogger(ShaderChunkRenderer.class);

    private final Map<ChunkShaderOptions, @Nullable GlProgram<ChunkShaderInterface>> programs = new Object2ObjectOpenHashMap<>();

    protected final RenderPassConfiguration<?> renderPassConfiguration;

    protected final RenderDevice device;

    protected GlProgram<ChunkShaderInterface> activeProgram;

    private static final boolean FADE_VARIANTS = !"false".equals(System.getProperty("velox.fadeVariants"));
    /** Velox: when the newest section in this pass's lists was loaded ({@link System#nanoTime}), or later. */
    protected long veloxNewestSection;

    protected final boolean enableLegacyGLPatches;

    protected final ChunkShaderEnvironment environment;

    // Velox: variants compiled ahead of use, and precompiled programs waiting for a warm-up draw (both off by default)
    private @Nullable ProgramPrecompiler<ChunkShaderOptions, GlProgram<ChunkShaderInterface>> veloxPrecompiler;
    protected final ArrayDeque<ChunkShaderOptions> veloxWarmupQueue = new ArrayDeque<>();
    private long veloxLastTick;

    public ShaderChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration, FogService fogService) {
        this.device = device;
        this.environment = new ChunkShaderEnvironment(fogService);
        this.renderPassConfiguration = renderPassConfiguration;
        // GLSL 1.30 needs none of the 1.20 patches
        this.enableLegacyGLPatches = ShaderLoader.useGlsl120();
        if (ShaderLoader.useLegacyGlsl()) {
            LOGGER.warn("System does not support modern GLSL, will attempt to patch terrain shaders");
        }
    }

    protected @Nullable GlProgram<ChunkShaderInterface> compileProgram(ChunkShaderOptions options) {
        GlProgram<ChunkShaderInterface> program = this.programs.get(options);

        if (program == null && !this.programs.containsKey(options)) {
            try {
                // Velox: finish a precompile already started for this variant instead of compiling it twice
                var pending = this.veloxPrecompiler != null ? this.veloxPrecompiler.take(options) : null;
                program = pending != null ? pending.finish() : this.createShader("blocks/block_layer_opaque", options);
            } catch(Exception e) {
                LOGGER.error("There was an error creating a chunk program. Terrain will not render until this is fixed.", e);
            }
            this.programs.put(options, program);
        }

        return program;
    }

    protected GlProgram<ChunkShaderInterface> createShader(String path, ChunkShaderOptions options) {
        if (VeloxShaderStartup.USES_PENDING_PROGRAMS) {
            return this.veloxStartShader(path, options).finish();
        }

        ShaderConstants constants = options.constants();
        var pass = options.pass();
        var generatedSources = VertexFetchGenerator.sources(pass.vertexType(),
                pass.primitiveType().getVerticesPerPrimitive(), pass.vertexFetchMode(), this.enableLegacyGLPatches);

        List<GlShader> loadedShaders = new ArrayList<>();

        loadedShaders.add(ShaderLoader.loadShader(ShaderType.VERTEX,
                "sodium:" + path + ".vsh", constants, generatedSources));

        loadedShaders.add(ShaderLoader.loadShader(ShaderType.FRAGMENT,
                "sodium:" + path + ".fsh", constants, generatedSources));

        try {
            var builder = GlProgram.builder("sodium:chunk_shader");
            loadedShaders.forEach(builder::attachShader);
            if (pass.vertexFetchMode() == VertexFetchMode.ATTRIBUTES) {
                int i = 0;
                for (var attr : ChunkVertexLayout.requireAttributes(pass.vertexType().getLayout()).getAttributes()) {
                    builder.bindAttribute(attr.getName(), i++);
                }
            }
            if (!this.enableLegacyGLPatches) {
                builder.bindFragmentData("fragColor", ChunkShaderBindingPoints.FRAG_COLOR);
            }
            return builder.link((shader) -> new DefaultChunkShaderInterface(shader, options, this.environment));
        } finally {
            loadedShaders.forEach(GlShader::delete);
        }
    }

    /**
     * Velox: {@link #createShader} without waiting for the compile, through the program binary cache when that is on.
     * Same sources and bindings as upstream's path.
     */
    protected PendingProgram<ChunkShaderInterface> veloxStartShader(String path, ChunkShaderOptions options) {
        ShaderConstants constants = options.constants();
        var pass = options.pass();
        var generatedSources = VertexFetchGenerator.sources(pass.vertexType(),
                pass.primitiveType().getVerticesPerPrimitive(), pass.vertexFetchMode(), this.enableLegacyGLPatches);

        String vertex = ShaderLoader.buildSource(ShaderType.VERTEX, "sodium:" + path + ".vsh", constants, generatedSources);
        String fragment = ShaderLoader.buildSource(ShaderType.FRAGMENT, "sodium:" + path + ".fsh", constants, generatedSources);

        Map<String, Integer> attributes = new LinkedHashMap<>();

        if (pass.vertexFetchMode() == VertexFetchMode.ATTRIBUTES) {
            int i = 0;
            for (var attr : ChunkVertexLayout.requireAttributes(pass.vertexType().getLayout()).getAttributes()) {
                attributes.put(attr.getName(), i++);
            }
        }

        Map<String, Integer> fragmentData = this.enableLegacyGLPatches ? Map.of() : Map.of("fragColor", ChunkShaderBindingPoints.FRAG_COLOR);

        return PendingProgram.start("sodium:chunk_shader", vertex, fragment, attributes, fragmentData,
                (shader) -> new DefaultChunkShaderInterface(shader, options, this.environment));
    }

    /**
     * Velox: with {@code velox.precompileShaders}, queues every pass and fog-mode variant on the first call and then
     * starts and finishes a few per call (at most one call per {@link VeloxShaderStartup#TICK_INTERVAL_NANOS}).
     */
    protected void veloxStartupTick() {
        if (!VeloxShaderStartup.PRECOMPILE) {
            return;
        }

        long now = System.nanoTime();

        if (this.veloxPrecompiler != null && now - this.veloxLastTick < VeloxShaderStartup.TICK_INTERVAL_NANOS) {
            return;
        }

        this.veloxLastTick = now;

        if (this.veloxPrecompiler == null) {
            this.veloxPrecompiler = VeloxShaderStartup.newPrecompiler(o -> this.veloxStartShader("blocks/block_layer_opaque", o));

            List<ChunkShaderOptions> variants = new ArrayList<>();
            var sampling = this.renderPassConfiguration.terrainSampling();

            for (var components : VeloxShaderStartup.fogVariants(this.getShaderComponents())) {
                this.renderPassConfiguration.getAllKnownRenderPasses()
                        .map(pass -> new ChunkShaderOptions(components, pass, sampling))
                        .filter(o -> !this.programs.containsKey(o))
                        .forEach(variants::add);
            }

            this.veloxPrecompiler.enqueue(variants);
        }

        if (this.veloxPrecompiler.isIdle()) {
            return;
        }

        this.veloxPrecompiler.tick(new ProgramPrecompiler.Sink<>() {
            @Override
            public void finished(ChunkShaderOptions options, GlProgram<ChunkShaderInterface> program) {
                if (programs.containsKey(options)) {
                    program.delete(); // compiled meanwhile by the usual path
                    return;
                }

                programs.put(options, program);

                if (VeloxShaderStartup.WARMUP) {
                    veloxWarmupQueue.add(options);
                }
            }

            @Override
            public void failed(ChunkShaderOptions options, RuntimeException error) {
                // Not stored: if the renderer ever needs this variant, it compiles it as usual and logs the error then.
                LOGGER.warn("Velox: precompiling a terrain program failed ({}); it will be compiled on first use", options.pass().name(), error);
            }
        });
    }

    /** Velox: a program already in the cache, without compiling (for warm-up draws). */
    protected @Nullable GlProgram<ChunkShaderInterface> veloxCachedProgram(ChunkShaderOptions options) {
        return this.programs.get(options);
    }

    protected List<ChunkShaderComponent.Factory<?>> getShaderComponents() {
        var componentFactories = new ArrayList<ChunkShaderComponent.Factory<?>>(4);
        componentFactories.add(this.environment.fogService().getFogMode());
        return componentFactories;
    }

    protected void begin(TerrainRenderPass pass) {
        pass.startDrawing();

        var components = getShaderComponents();
        var sampling = this.renderPassConfiguration.terrainSampling();

        this.activeProgram = this.compileProgram(new ChunkShaderOptions(components, pass, sampling));

        // Velox: the fade-in lasts a fraction of a second, but its program looks up a table for every vertex and tests
        // the result for every pixel. With every section in view fully faded in it changes nothing, so use one without.
        if (FADE_VARIANTS && this.activeProgram != null) {
            long fade = this.activeProgram.getInterface().fadeNanos();

            if (fade > 0) {
                // compiled together with the other one, not in the middle of playing
                var plain = this.compileProgram(new ChunkShaderOptions(components, pass, sampling, false));

                if (plain != null && System.nanoTime() - this.veloxNewestSection >= fade) {
                    this.activeProgram = plain;
                }
            }
        }

        if (this.activeProgram != null) {
            this.activeProgram.bind();
            this.activeProgram.getInterface()
                    .setupState(pass);
        }
    }

    protected void end(TerrainRenderPass pass) {
        if (this.activeProgram != null) {
            this.activeProgram.getInterface().restoreState();
            this.activeProgram.unbind();
            this.activeProgram = null;
        }


        pass.endDrawing();
    }

    @Override
    public void delete(CommandList commandList) {
        if (this.veloxPrecompiler != null) {
            this.veloxPrecompiler.clear();
        }

        this.veloxWarmupQueue.clear();

        this.programs.values().stream().filter(Objects::nonNull)
                .forEach(GlProgram::delete);
        this.renderPassConfiguration.terrainSampling().delete();
    }

    @Override
    public RenderPassConfiguration<?> getRenderPassConfiguration() {
        return this.renderPassConfiguration;
    }
}
