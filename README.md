# Velox Beta

The renderer of [Gore Client](https://github.com/GoreClient/gore-client), for Minecraft 1.8.9 and 1.7.10. Made by 129_.

Velox is a changed version of [Celeritas](https://git.taumc.org/embeddedt/celeritas) by embeddedt, which comes from Embeddium and Sodium. It starts from Celeritas commit `f4c050b44493b827b8ec5569f6c7d2927509a350`. The first commit in this repository has the original version of the files we kept, the later ones are our changes, last made on 2026-12-27 for Gore Client 0.1.35.

Please do not ask the Celeritas authors for help with Velox. Their own readme is kept in [CELERITAS-README.md](CELERITAS-README.md).

## What is where

| Folder | What it is |
| --- | --- |
| `common` | The renderer core |
| `ornithe` | The parts for Minecraft 1.8.9 and 1.7.10 |
| `vulkan` | Our Vulkan engine (Rust), its Java side and its shaders |

The parts of Celeritas for Forge and newer Minecraft versions are left out, because Gore Client does not use them.

## Building

You need JDK 25 and JDK 21.

```
./gradlew -Pceleritas_target_versions=1.8.9 -Pceleritas_target_subprojects=ornithe :ornithe:1.8.9:packageJar
./gradlew -Pceleritas_target_versions=1.7.10 -Pceleritas_target_subprojects=ornithe :ornithe:1.7.10:packageJar
```

The Vulkan engine:

```
cd vulkan/native
cargo build --release --target x86_64-pc-windows-gnullvm
```

`gore-vulkan.jar` is the classes from `vulkan/java`, that `gore_vk.dll` in `natives`, and `shaderc.dll` from [shaderc](https://github.com/google/shaderc) beside it.

## License

[LGPL-3.0](COPYING.LESSER), the license of Celeritas. It builds on the [GPL-3.0](COPYING), so Velox fits inside Gore Client, which is GPL-3.0. shaderc is Apache-2.0, see `vulkan/LICENSE-shaderc.txt`. The names in `velox-gen2-v3.jar` and `velox-gen2-1710.jar` come from [Feather](https://github.com/OrnitheMC/feather-mappings) by OrnitheMC (CC0).
