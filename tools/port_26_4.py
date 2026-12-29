#!/usr/bin/env python3
"""Rewrites a COPY of this repository from Minecraft 26.3 to 26.4.

The 26.3 sources are the only ones anyone edits. CI copies them and runs this on the copy:
    python3 tools/port_26_4.py <copy>
"""
import pathlib, re, sys

MC = "26.4.1"
FABRIC_API = "0.170.1+26.4.1"
NEOFORGE = "26.4.1.7-beta"
FORGE = "26.4.1-68.0.2"

root = pathlib.Path(sys.argv[1]).resolve()
if root == pathlib.Path(__file__).resolve().parents[1]:
    sys.exit("refusing to rewrite the original checkout: pass a copy")

def edit(rel, old, new):
    """An exact replacement that must still match, so a changed 26.3 source cannot be skipped silently."""
    path = root / rel
    text = path.read_text(encoding="utf-8")
    if old not in text:
        sys.exit(f"port_26_4: {rel} no longer contains: {old}")
    path.write_text(text.replace(old, new), encoding="utf-8")

CPG = "src/main/java/ua/cpg/"

# Calls that hand a widget a different mouse position: 26.4 reads it from the graphics object.
edit(CPG + "CoProtScreen.java",
     "super.extractRenderState(graphics, underPopup ? -1 : mouseX, underPopup ? -1 : mouseY, partialTick);",
     "if (underPopup) {\n            graphics.extractWithoutMouse(() -> super.extractRenderState(graphics));\n"
     "        } else {\n            super.extractRenderState(graphics);\n        }")
edit(CPG + "ColourScreen.java",
     "placed.widget().extractRenderState(graphics, mouseX, viewMouseY, partialTick);",
     "if (pointerInView) {\n                placed.widget().extractRenderState(graphics);\n            } else {\n"
     "                graphics.extractWithoutMouse(() -> placed.widget().extractRenderState(graphics));\n            }")

edit(CPG + "Names.java", "Item bucket = fluid.getType().getBucket();",
     "var bucketKey = fluid.getType().getBucket();\n                Item bucket = bucketKey == null ? null"
     " : net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(bucketKey);")
for name in ("INWORLD_HEADER", "INWORLD_FOOTER"):
    edit(CPG + "Draw.java", f"Screen.{name}_SEPARATOR",
         f'net.minecraft.resources.Identifier.withDefaultNamespace("textures/gui/{name.lower()}_separator.png")')

OVERRIDE = re.compile(
    r"((?:public|protected) void extract(?:Background|RenderState|WidgetRenderState|Contents))"
    r"\(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick\) \{")
LOCALS = (r"\1(GuiGraphicsExtractor graphics) {\n"
          "        int mouseX = graphics.mouseX();\n"
          "        int mouseY = graphics.mouseY();\n"
          "        float partialTick = graphics.deltaTracker().getGameTimeDeltaPartialTick(false);")
CALL = re.compile(r"(\.extract(?:Background|RenderState|WidgetRenderState|Contents))"
                  r"\(graphics, mouseX, mouseY, partialTick\)")
# AbstractWidget.visible is protected in 26.4.
OTHERS = r"((?:widget|box|this\.valueInput|this\.writtenBox|field\.box\(\)))\.visible"

edit(CPG + "ThemedButton.java", "Minecraft().mouseHandler.isLeftPressed()",
     "(org.lwjgl.sdl.SDLMouse.SDL_GetMouseState((java.nio.FloatBuffer) null, null)"
     " & org.lwjgl.sdl.SDLMouse.SDL_BUTTON_LMASK) != 0")
edit(CPG + "Draw.java", "RenderPipeline pipeline = RenderPipelines.GUI_TEXTURED;",
     "var pipeline = RenderPipelines.GUI_TEXTURED;")

for base in ("src/main/java", "neoforge/src/main/java", "forge/src/main/java"):
    for path in (root / base).rglob("*.java"):
        text = path.read_text(encoding="utf-8")
        text = OVERRIDE.sub(LOCALS, text)
        text = CALL.sub(r"\1(graphics)", text)
        text = re.sub(OTHERS + r" = ([^;]+);", r"\1.setVisible(\2);", text)
        text = re.sub(OTHERS + r"\b", r"\1.isVisible()", text)
        text = re.sub(r"\b(message|this\.itemInfo)\.visit\(\(style", r"\1.visitUnbounded((style", text)
        text = text.replace("net.minecraft.client.renderer.RenderPipelines",
                            "net.minecraft.client.renderer.pipeline.RenderPipelines")
        text = text.replace("com.mojang.renderpearl.api.pipeline.RenderPipeline",
                            "com.mojang.blaze3d.pipeline.RenderPipeline")
        text = re.sub(r"\bRenderPipelines\.GUI_TEXTURED\b", "net.minecraft.client.gui.GuiPipeline.TEXTURED", text)
        path.write_text(text, encoding="utf-8")

# Versions and mod metadata.
edit("gradle.properties", "minecraft_version=26.3", f"minecraft_version={MC}")
edit("gradle.properties", "minecraft_dep=~26.3", "minecraft_dep=~26.4")
edit("gradle.properties", "version=2.1.0-fork+26.3", "version=2.1.0-fork+26.4")
edit("gradle.properties", "fabric_api_version=0.169.4+26.3", f"fabric_api_version={FABRIC_API}")
edit("neoforge/build.gradle", "26.3.0.119", NEOFORGE)
edit("neoforge/build.gradle", "fork+26.3-neoforge", "fork+26.4-neoforge")
edit("forge/build.gradle", "26.3-66.1.13", FORGE)
edit("forge/build.gradle", "fork+26.3-forge", "fork+26.4-forge")
edit("src/main/resources/fabric.mod.json", '"~26.3"', '"~26.4"')
edit("src/main/resources/fabric.mod.json", '"2.0.0+26.3"', '"2.1.0-fork+26.4"')
for toml in ("neoforge/src/main/resources/META-INF/neoforge.mods.toml", "forge/src/main/resources/META-INF/mods.toml"):
    edit(toml, "fork+26.3", "fork+26.4")
    edit(toml, "[26.3,26.4)", "[26.4,26.5)")
edit("neoforge/src/main/resources/META-INF/neoforge.mods.toml", '"[26.3,)"', '"[26.4.1.0-alpha,)"')
edit("forge/src/main/resources/META-INF/mods.toml", 'loaderVersion="[66,)"', 'loaderVersion="[68,)"')
edit("forge/src/main/resources/META-INF/mods.toml", 'versionRange="[66,)"', 'versionRange="[68,)"')
print("ported to", MC)
