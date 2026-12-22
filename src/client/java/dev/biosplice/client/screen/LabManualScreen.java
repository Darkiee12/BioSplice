package dev.biosplice.client.screen;

import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import dev.biosplice.block.BlueprintHologramMath;
import dev.biosplice.blueprint.LabBlueprintCatalog;
import dev.biosplice.blueprint.LabBlueprintCatalog.BlueprintEntry;
import dev.biosplice.blueprint.LabBlueprintCatalog.BlueprintLayer;
import dev.biosplice.blueprint.LabBlueprintCatalog.BlueprintVariant;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LabManualScreen extends Screen {
    private static final int TAB_STEP = 20;
    private static final int TAB_HEIGHT = 18;

    private static int activeTab = 0;
    private static int activeLayer = 0;
    private static int samplePage = 0;
    private static final Map<String, Integer> selectedVariants = new HashMap<>();

    private final Map<Character, LegendEntry> legend = new LinkedHashMap<>();
    private final List<BlueprintEntry> blueprints = LabBlueprintCatalog.all();
    private final List<String> tabLabels = new ArrayList<>();
    private final List<MobSampleRow> sampleRows = new ArrayList<>();

    private int materialsScroll = 0;
    private int notesScroll = 0;
    private int materialsMaxScroll = 0;
    private int notesMaxScroll = 0;
    private int legAreaX;
    private int legAreaY;
    private int legAreaW;
    private int legAreaH;
    private int noteAreaX;
    private int noteAreaY;
    private int noteAreaW;
    private int noteAreaH;

    public LabManualScreen() {
        super(Component.literal("BioSplice Lab Manual"));
        initLegend();
        tabLabels.add("Overview");
        for (BlueprintEntry entry : blueprints) {
            tabLabels.add(entry.tabLabel());
        }
        tabLabels.add("Mob Samples");
        initSamples();
    }

    private void initLegend() {
        legend.put('C', new LegendEntry(new ItemStack(BioSpliceRegistries.LAB_CASING_BLOCK), "Bio-Lab Casing", "Interchangeable with Lab Glass anywhere on the pod shell."));
        legend.put('G', new LegendEntry(new ItemStack(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK), "Lab Glass (Block / Pane)", "Use Lab Glass Panes for walls and Lab Glass Blocks for roofs/floors — both work anywhere."));
        legend.put('D', new LegendEntry(new ItemStack(BioSpliceRegistries.AIRLOCK_DOOR_BLOCK), "Containment Airlock Door", "Modular 1x1 connectable door. Tile any size (2x2, 3x3, 3x4) for large mobs."));
        legend.put('O', new LegendEntry(new ItemStack(BioSpliceRegistries.TRANSFORMATION_POD_BLOCK), "Pod Controller", "Place in any pod wall facing outward. Load Spliced Vial & click Start."));
        legend.put('A', new LegendEntry(new ItemStack(BioSpliceRegistries.RESTRAINT_ARM_BLOCK), "Robotic Restraint Arm", "4 required. Flush wall-mount blocks extending up to 10 blocks with DNA fluid pulses."));
        legend.put('H', new LegendEntry(new ItemStack(BioSpliceRegistries.STASIS_HELMET_RIG_BLOCK), "Stasis Helmet Rig", "1 required. Hang below ceiling center or embed inside the ceiling."));
        legend.put('P', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_PIPE_BLOCK), "Bio-Fluid Pipe", "Connects Pump to Pod/Purifier/Deionizer or Grinder to Extractor."));
        legend.put('U', new LegendEntry(new ItemStack(BioSpliceRegistries.FLUID_PUMP_BLOCK), "Bio-Fluid Pump", "Place directly touching Water. Floods the Pod chamber & feeds the Vial Purifier."));
        legend.put('E', new LegendEntry(new ItemStack(BioSpliceRegistries.DNA_ANALYZER_BLOCK), "DNA Extractor", "Base unit. Hoppers: Top/Side vials, Bottom finished DNA vial. Shift-click to insert/take."));
        legend.put('B', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_INTAKE_PORT_BLOCK), "Bio-Grinder Press", "Crushes mob samples into titration droplets for the DNA Extractor below."));
        legend.put('S', new LegendEntry(new ItemStack(BioSpliceRegistries.DNA_SPLICER_BLOCK), "DNA Splicer", "Splices Origin + Target DNA, or refines 2 matching low-purity DNA vials into 1 higher-purity vial."));
        legend.put('V', new LegendEntry(new ItemStack(BioSpliceRegistries.VIAL_PURIFIER_BLOCK), "Vial Purifier", "Top: Any Vial (recycles Dirty, Wasted, DNA & Spliced). Side: Water/Pipe or Bucket. Bottom: Clean Vials."));
        legend.put('X', new LegendEntry(new ItemStack(BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK), "Blood Extractor Station", "Standalone! Insert Empty Bio-Vial & Shift+Right-Click for Human DNA, or connect rear port to a Pipe / Bio-Replicator."));
        legend.put('t', new LegendEntry(new ItemStack(BioSpliceRegistries.PERFUSION_TUBING_BLOCK), "Perfusion Tubing", "Glass conduit carrying Saline, Blood, or Lysate between wet-lab blocks."));
        legend.put('r', new LegendEntry(new ItemStack(BioSpliceRegistries.PERFUSION_RESERVOIR_BLOCK), "Perfusion Reservoir", "Stores up to 16 units of Saline or Blood for the Bio-Replicator."));
        legend.put('F', new LegendEntry(new ItemStack(BioSpliceRegistries.CRYO_FREEZER_BLOCK), "Cryo-Freezer", "Freezes Human & Spliced Vials to stop decay. Hoppers: Top vials, Side ice, Bottom out."));
        legend.put('M', new LegendEntry(new ItemStack(BioSpliceRegistries.LAB_MONITOR_BLOCK), "Lab Console Monitor", "Shows machine status & telemetry (Shift+Click to view live CCTV camera feed)."));
        legend.put('K', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BLOCK), "Bio-Conveyor Controller", "Side console on deck (Y+1) facing front. Load vials & collect random-purity DNA. Hopper-compatible."));
        legend.put('R', new LegendEntry(new ItemStack(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK), "Dissolution Booth Core", "Center floor pad inside the 5x6x4 Booth. Hydraulic presses squeeze subjects above it."));
        legend.put('T', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK), "Bio-Conveyor Belt", "3x in line leading into Booth Core. Carries captured mobs or players into the booth."));
        legend.put('I', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK), "Bio-Intake Gate", "Front entrance of the belt with stepped ramp. Mobs or players stepping in get pulled in."));
        legend.put('L', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_EMITTER_ARM_BLOCK), "Bio-Emitter Arm", "2 required (1 left, 1 right inside the booth at Y+1). Fires dissolution lasers into the subject."));
        legend.put('N', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BLOCK), "Bio-Fusion Controller", "Flush front-center of the 9x5x6 Twin-Chamber Bio-Fusion Assembly (2 isolated 3x3x3 bays)."));
        legend.put('Z', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_LINK_ROUTER_BLOCK), "Bio-Link Router", "Indoor uplink receiver. Bridges rooftop Uplink Dish to the Bio-Replicator Core."));
        legend.put('Y', new LegendEntry(new ItemStack(BioSpliceRegistries.UPLINK_DISH_BLOCK), "Phased-Array Uplink Dish", "Rooftop Starlink-style dish. Requires clear sky above; links within 12h / +32Y of Router."));
        legend.put('v', new LegendEntry(new ItemStack(BioSpliceRegistries.CLONE_VAT_CONTROLLER_BLOCK), "Bio-Replicator Core", "Front-center of the 5x6x5 Bio-Replicator base. Tap with Assembly Hammer to seal the curved glass cylinder."));
        legend.put('k', new LegendEntry(new ItemStack(BioSpliceRegistries.CLONE_VAT_INTAKE_BLOCK), "Bio-Replicator Port", "Place in the 5x5 base. Hopper-friendly input for Bones, Sterile Tissue, Blood, Saline, and Vials."));
        legend.put('s', new LegendEntry(new ItemStack(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK), "Lab Glass or Stained Glass", "Forms the 3-tall glass walls. Hammering the Bio-Replicator Core seals all 48 blocks into a curved cylinder."));
        legend.put('d', new LegendEntry(new ItemStack(BioSpliceRegistries.DRONE_STATION_CORE_BLOCK), "Drone Station Core", "Hammer-lock 3x1x3 pad. Click with Spliced Vial to task, empty hand for GUI, Shift+Click to cancel."));
        legend.put('y', new LegendEntry(new ItemStack(BioSpliceRegistries.DRONE_SUPPLY_BAY_BLOCK), "Drone Supply Bay", "Hoppers: Side/Top = Slowness Potions (any level), Bottom = recovered armor & empty bottles."));
        legend.put('W', new LegendEntry(new ItemStack(Items.WATER_BUCKET), "Water Source", "Place at least 1 Water block touching the Bio-Fluid Pump (2x2 recommended)."));
        legend.put('_', new LegendEntry(ItemStack.EMPTY, "Open Air Gap (Required)", "MUST stay empty air! The 3D glass vial, droplets, or growing clone render here."));
    }

    private void initSamples() {
        sampleRows.add(new MobSampleRow("Horse", new ItemStack(Items.LEATHER), "Leather"));
        sampleRows.add(new MobSampleRow("Cow", new ItemStack(Items.BEEF), "Raw Beef / Milk Bucket"));
        sampleRows.add(new MobSampleRow("Donkey", new ItemStack(BioSpliceRegistries.DONKEY_HAIR), "Donkey Hair Tuft"));
        sampleRows.add(new MobSampleRow("Camel", new ItemStack(BioSpliceRegistries.CAMEL_TUFT), "Camel Wool Tuft"));
        sampleRows.add(new MobSampleRow("Cat", new ItemStack(BioSpliceRegistries.CAT_WHISKER), "Cat Whisker"));
        sampleRows.add(new MobSampleRow("Wolf", new ItemStack(BioSpliceRegistries.WOLF_FUR), "Wolf Fur Tuft"));
        sampleRows.add(new MobSampleRow("Bat", new ItemStack(BioSpliceRegistries.BAT_WING), "Bat Wing Membrane"));
        sampleRows.add(new MobSampleRow("Allay", new ItemStack(BioSpliceRegistries.ALLAY_DUST), "Allay Stardust"));
        sampleRows.add(new MobSampleRow("Frog", new ItemStack(BioSpliceRegistries.FROG_MUCUS), "Frog Mucus / Froglight"));
        sampleRows.add(new MobSampleRow("Parrot", new ItemStack(BioSpliceRegistries.PARROT_FEATHER), "Parrot Feather"));
        sampleRows.add(new MobSampleRow("Dolphin", new ItemStack(BioSpliceRegistries.DOLPHIN_SCALE), "Dolphin Scale"));
        sampleRows.add(new MobSampleRow("Slime", new ItemStack(Items.SLIME_BALL), "Slimeball / Slime Block"));
        sampleRows.add(new MobSampleRow("Chicken", new ItemStack(Items.FEATHER), "Feather / Egg"));
        sampleRows.add(new MobSampleRow("Spider", new ItemStack(Items.STRING), "String / Spider Eye"));
        sampleRows.add(new MobSampleRow("Enderman", new ItemStack(Items.ENDER_PEARL), "Ender Pearl"));
        sampleRows.add(new MobSampleRow("Squid", new ItemStack(Items.INK_SAC), "Ink Sac"));
        sampleRows.add(new MobSampleRow("Salmon", new ItemStack(Items.SALMON), "Raw / Cooked Salmon / Bucket"));
        sampleRows.add(new MobSampleRow("Pufferfish", new ItemStack(Items.PUFFERFISH), "Pufferfish / Bucket"));
        sampleRows.add(new MobSampleRow("Polar Bear", new ItemStack(BioSpliceRegistries.POLAR_BEAR_FUR), "Polar Bear Fur"));
        sampleRows.add(new MobSampleRow("Panda", new ItemStack(BioSpliceRegistries.PANDA_FUR), "Panda Fur"));
        sampleRows.add(new MobSampleRow("Rabbit", new ItemStack(Items.RABBIT_HIDE), "Rabbit Hide"));
        sampleRows.add(new MobSampleRow("Llama", new ItemStack(BioSpliceRegistries.LLAMA_FUR), "Llama Fur"));
        sampleRows.add(new MobSampleRow("Copper Golem", new ItemStack(Items.COPPER_GOLEM_STATUE.weathering().unaffected()), "Copper Golem Statue / Copper Block (8 variants)"));
        sampleRows.add(new MobSampleRow("Snow Golem", new ItemStack(Items.SNOW_BLOCK), "Snow Block"));
        sampleRows.add(new MobSampleRow("Blaze", new ItemStack(Items.BLAZE_ROD), "Blaze Rod"));
        sampleRows.add(new MobSampleRow("Guardian", new ItemStack(BioSpliceRegistries.GUARDIAN_SPINE), "Guardian Spine"));
        sampleRows.add(new MobSampleRow("Elder Guardian", new ItemStack(BioSpliceRegistries.ELDER_GUARDIAN_EYE), "Elder Guardian Eye"));
        sampleRows.add(new MobSampleRow("Vex", new ItemStack(BioSpliceRegistries.VEX_ESSENCE), "Vex Ectoplasm"));
        sampleRows.add(new MobSampleRow("Endermite", new ItemStack(BioSpliceRegistries.ENDERMITE_SHELL), "Endermite Carapace"));
        sampleRows.add(new MobSampleRow("Silverfish", new ItemStack(Items.POTION), "Potion of Infestation"));
        sampleRows.add(new MobSampleRow("Armadillo", new ItemStack(Items.ARMADILLO_SCUTE), "Armadillo Scute"));
        sampleRows.add(new MobSampleRow("Axolotl", new ItemStack(BioSpliceRegistries.AXOLOTL_GILL), "Axolotl Gill Frill"));
        sampleRows.add(new MobSampleRow("Player", new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE), "Blood Extractor / Syringe"));
    }

    private Layout computeLayout() {
        int margin = 12;
        int panelW = Math.max(360, this.width - margin * 2);
        int panelH = Math.max(220, this.height - margin * 2);
        int x0 = (this.width - panelW) / 2;
        int y0 = (this.height - panelH) / 2;
        int sidebarW = Math.max(96, Math.min(132, panelW / 5));
        int sideX = x0 + 6;
        int sideY = y0 + 28;
        int cx = sideX + sidebarW + 6;
        int cy = sideY;
        int cw = panelW - sidebarW - 18;
        int ch = panelH - 34;
        return new Layout(x0, y0, panelW, panelH, sidebarW, sideX, sideY, cx, cy, cw, ch);
    }

    private int variantIndexFor(BlueprintEntry entry) {
        if (BlueprintHologramRenderer.isBlueprintSelected(entry.id())) {
            int synced = BlueprintHologramRenderer.activeVariantIndex();
            selectedVariants.put(entry.id(), synced);
            return synced;
        }
        return selectedVariants.getOrDefault(entry.id(), 0);
    }

    private boolean isCreativePlayer() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player instanceof LocalPlayer && mc.player.isCreative();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Layout lay = computeLayout();

        g.fill(0, 0, this.width, this.height, 0xA0020617);
        g.fill(lay.x0, lay.y0, lay.x0 + lay.panelW, lay.y0 + lay.panelH, 0xF40B1220);
        g.outline(lay.x0, lay.y0, lay.panelW, lay.panelH, 0xFF22D3EE);
        g.fill(lay.x0 + 1, lay.y0 + 1, lay.x0 + lay.panelW - 1, lay.y0 + 22, 0xFF0F1C2E);
        g.fill(lay.x0 + 1, lay.y0 + 22, lay.x0 + lay.panelW - 1, lay.y0 + 23, 0xFF164E63);

        g.item(new ItemStack(BioSpliceRegistries.LAB_MANUAL), lay.x0 + 6, lay.y0 + 3);
        String headerTitle = "BioSplice Lab Manual";
        if (BlueprintHologramRenderer.isActive()) {
            headerTitle += "  |  Active Tool: " + BlueprintHologramRenderer.activeTitle();
        }
        g.text(this.font, fit(headerTitle, lay.panelW - 96), lay.x0 + 26, lay.y0 + 8, 0xFF67E8F9);

        int cfgX = lay.x0 + lay.panelW - 48;
        int cfgY = lay.y0 + 4;
        boolean cfgHover = inRect(mouseX, mouseY, cfgX, cfgY, 26, 14);
        g.fill(cfgX, cfgY, cfgX + 26, cfgY + 14, cfgHover ? 0xFF0E7490 : 0xFF1E293B);
        g.outline(cfgX, cfgY, 26, 14, cfgHover ? 0xFF67E8F9 : 0xFF475569);
        g.centeredText(this.font, "Cfg", cfgX + 13, cfgY + 3, 0xFFFFFFFF);

        int closeX = lay.x0 + lay.panelW - 18;
        int closeY = lay.y0 + 4;
        boolean closeHover = inRect(mouseX, mouseY, closeX, closeY, 14, 14);
        g.fill(closeX, closeY, closeX + 14, closeY + 14, closeHover ? 0xFF991B1B : 0xFF1E293B);
        g.outline(closeX, closeY, 14, 14, closeHover ? 0xFFF87171 : 0xFF475569);
        g.centeredText(this.font, "X", closeX + 7, closeY + 3, 0xFFFFFFFF);

        g.fill(lay.sideX, lay.sideY, lay.sideX + lay.sidebarW, lay.y0 + lay.panelH - 6, 0xFF09101D);
        g.outline(lay.sideX, lay.sideY, lay.sidebarW, lay.panelH - 34, 0xFF1E293B);

        int step = Math.min(TAB_STEP, Math.max(15, (lay.panelH - 44) / Math.max(1, tabLabels.size())));
        int tabH = Math.max(13, step - 2);
        for (int i = 0; i < tabLabels.size(); i++) {
            int ty = lay.sideY + 4 + i * step;
            boolean selected = (i == activeTab);
            boolean hover = inRect(mouseX, mouseY, lay.sideX + 3, ty, lay.sidebarW - 6, tabH);
            int bg = selected ? 0xFF0E7490 : (hover ? 0xFF162436 : 0xFF0F172A);
            int border = selected ? 0xFF67E8F9 : 0xFF1E293B;
            g.fill(lay.sideX + 3, ty, lay.sideX + lay.sidebarW - 3, ty + tabH, bg);
            g.outline(lay.sideX + 3, ty, lay.sidebarW - 6, tabH, border);
            if (selected) {
                g.fill(lay.sideX + 3, ty + 2, lay.sideX + 5, ty + tabH - 2, 0xFF67E8F9);
            }
            String label = tabLabels.get(i);
            if (i >= 1 && i <= blueprints.size() && BlueprintHologramRenderer.isBlueprintSelected(blueprints.get(i - 1).id())) {
                label = "* " + label;
            }
            g.text(this.font, fit(label, lay.sidebarW - 14), lay.sideX + 9, ty + Math.max(2, (tabH - 8) / 2), selected ? 0xFFFFFFFF : 0xFFCBD5E1);
        }

        g.fill(lay.cx, lay.cy, lay.cx + lay.cw, lay.cy + lay.ch, 0xFF09101D);
        g.outline(lay.cx, lay.cy, lay.cw, lay.ch, 0xFF1E293B);

        if (activeTab == 0) {
            renderOverview(g, lay.cx, lay.cy, lay.cw, lay.ch);
        } else if (activeTab >= 1 && activeTab <= blueprints.size()) {
            renderBlueprint(g, blueprints.get(activeTab - 1), lay.cx, lay.cy, lay.cw, lay.ch, mouseX, mouseY);
        } else {
            renderMobSamples(g, lay.cx, lay.cy, lay.cw, lay.ch, mouseX, mouseY);
        }
    }

    private void renderOverview(GuiGraphicsExtractor g, int cx, int cy, int cw, int ch) {
        g.text(this.font, "Lab Workflow — 5 Steps to Transform", cx + 10, cy + 8, 0xFF67E8F9);
        g.fill(cx + 10, cy + 20, cx + cw - 10, cy + 21, 0xFF164E63);

        Object[][] steps = {
                {new ItemStack(BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK), "1. Sample Your DNA", "Load Empty Bio-Vial into Blood Extractor & Shift+Right-Click (no DNA Extractor needed)."},
                {new ItemStack(BioSpliceRegistries.DNA_ANALYZER_BLOCK), "2. Extract Mob DNA", "Grind mob samples at Y+2 above Extractor (keep Y+1 air!)."},
                {new ItemStack(BioSpliceRegistries.DNA_SPLICER_BLOCK), "3. Splice & Freeze", "Combine Origin + Target DNA. Freeze Spliced Vials in Cryo-Freezer to stop decay."},
                {new ItemStack(BioSpliceRegistries.TRANSFORMATION_POD_BLOCK), "4. Build Pod + Water", "Choose 5x5x5, 7x7x7, 9x9x9, or 11x11x11 shell, Airlock Doors, 4 Arms, Helmet, Water Pump."},
                {new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL), "5. Start Sequence", "Load Spliced Vial in Pod Controller, step inside, hit Start."}
        };

        int rowH = Math.min(34, Math.max(26, (ch - 92) / steps.length));
        for (int i = 0; i < steps.length; i++) {
            int ry = cy + 26 + i * (rowH + 4);
            g.fill(cx + 10, ry, cx + cw - 10, ry + rowH, 0xFF0F172A);
            g.outline(cx + 10, ry, cw - 20, rowH, 0xFF1E293B);
            g.item((ItemStack) steps[i][0], cx + 15, ry + Math.max(4, (rowH - 16) / 2));
            g.text(this.font, (String) steps[i][1], cx + 38, ry + 5, 0xFF7DD3FC);
            g.text(this.font, fit((String) steps[i][2], cw - 52), cx + 38, ry + 16, 0xFFCBD5E1);
        }

        int boxY = cy + ch - 52;
        g.fill(cx + 10, boxY, cx + cw - 10, cy + ch - 8, 0xFF0F1C2E);
        g.outline(cx + 10, boxY, cw - 20, 44, 0xFF0E7490);
        g.text(this.font, "Litematica-Style Manual Tool Controls", cx + 16, boxY + 5, 0xFF67E8F9);
        g.text(this.font, fit("Select any blueprint -> R-Click Block: Place/Move | L-Click: Rotate | Shift+R-Click: Cycle Size | Shift+L-Click: Clear", cw - 32), cx + 16, boxY + 18, 0xFFE2E8F0);
        g.text(this.font, fit("Alt+Scroll: Nudge along look direction | Ctrl+Scroll: Slice Render Layer | Creative Mode: Instant Build button", cw - 32), cx + 16, boxY + 30, 0xFF94A3B8);
    }

    private ActionBarRects computeActionBar(BlueprintEntry entry, int cx, int cy, int cw) {
        int barY = cy + 24;
        int h = 16;
        int x = cx + 8;

        int toolW = 94;
        Rect toolBtn = new Rect(x, barY, toolW, h);
        x += toolW + 5;

        Rect sizeBtn = new Rect(0, 0, 0, 0);
        if (entry.hasMultipleSizes()) {
            int sizeW = 78;
            sizeBtn = new Rect(x, barY, sizeW, h);
            x += sizeW + 5;
        }

        Rect rotateBtn = new Rect(0, 0, 0, 0);
        if (BlueprintHologramRenderer.isBlueprintSelected(entry.id())) {
            int rotW = 64;
            rotateBtn = new Rect(x, barY, rotW, h);
            x += rotW + 5;
        }

        Rect buildBtn = new Rect(0, 0, 0, 0);
        if (isCreativePlayer()) {
            int buildW = 88;
            buildBtn = new Rect(cx + cw - buildW - 8, barY, buildW, h);
        }

        return new ActionBarRects(toolBtn, sizeBtn, rotateBtn, buildBtn);
    }

    private void renderBlueprint(GuiGraphicsExtractor g, BlueprintEntry entry, int cx, int cy, int cw, int ch, int mouseX, int mouseY) {
        int vIdx = variantIndexFor(entry);
        BlueprintVariant variant = entry.variantAt(vIdx);
        int layerCount = variant.layers().size();
        if (activeLayer >= layerCount) activeLayer = 0;
        BlueprintLayer layer = variant.layers().get(activeLayer);

        g.text(this.font, fit(variant.title() + " — " + layer.title(), cw - 68), cx + 8, cy + 7, 0xFF67E8F9);

        int prevX = cx + cw - 52;
        int nextX = cx + cw - 28;
        int btnY = cy + 4;
        drawMiniBtn(g, prevX, btnY, 20, 14, "<", mouseX, mouseY, activeLayer > 0);
        drawMiniBtn(g, nextX, btnY, 20, 14, ">", mouseX, mouseY, activeLayer < layerCount - 1);

        ActionBarRects bar = computeActionBar(entry, cx, cy, cw);
        boolean isSelected = BlueprintHologramRenderer.isBlueprintSelected(entry.id());
        drawStyledBtn(
                g, bar.toolBtn,
                isSelected ? "Clear Tool" : "Select Tool",
                mouseX, mouseY,
                isSelected ? 0xFF7F1D1D : 0xFF164E63,
                isSelected ? 0xFF991B1B : 0xFF0E7490,
                isSelected ? 0xFFF87171 : 0xFF22D3EE
        );

        if (bar.sizeBtn.w > 0) {
            drawStyledBtn(
                    g, bar.sizeBtn,
                    "Size: " + variant.sizeLabel(),
                    mouseX, mouseY,
                    0xFF1E293B, 0xFF334155, 0xFF38BDF8
            );
        }

        if (bar.rotateBtn.w > 0) {
            String dirTag = BlueprintHologramRenderer.activeFacing().getName().toUpperCase(Locale.ROOT);
            drawStyledBtn(
                    g, bar.rotateBtn,
                    "Rot: " + dirTag.charAt(0),
                    mouseX, mouseY,
                    0xFF1E293B, 0xFF334155, 0xFF67E8F9
            );
        }

        if (bar.buildBtn.w > 0) {
            drawStyledBtn(
                    g, bar.buildBtn,
                    "Instant Build",
                    mouseX, mouseY,
                    0xFF14532D, 0xFF166534, 0xFF4ADE80
            );
        }

        int pillY = cy + 45;
        int pillW = Math.min(24, Math.max(18, (cw - 20) / Math.max(1, layerCount) - 3));
        for (int i = 0; i < layerCount; i++) {
            int px = cx + 8 + i * (pillW + 3);
            if (px + pillW > cx + cw - 8) break;
            boolean sel = (i == activeLayer);
            boolean hov = inRect(mouseX, mouseY, px, pillY, pillW, 13);
            g.fill(px, pillY, px + pillW, pillY + 13, sel ? 0xFF0E7490 : (hov ? 0xFF1E293B : 0xFF0F172A));
            g.outline(px, pillY, pillW, 13, sel ? 0xFF67E8F9 : 0xFF334155);
            g.centeredText(this.font, "L" + (i + 1), px + pillW / 2, pillY + 3, sel ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        int bodyTop = cy + 64;
        int noteH = 54;
        int bodyH = Math.max(72, ch - (bodyTop - cy) - noteH - 10);
        int gridBoxW = Math.max(120, Math.min(cw - 160, Math.min((int) (cw * 0.52), bodyH)));
        int gridBoxH = bodyH;

        String[] rows = layer.grid();
        int gridH = rows.length;
        int gridW = rows[0].length();
        int cell = BlueprintHologramMath.computeManualGridCellSize(gridW, gridH, gridBoxW - 10, gridBoxH - 10);
        int gridPxW = gridW * cell;
        int gridPxH = gridH * cell;
        int gx = cx + 10 + Math.max(0, (gridBoxW - gridPxW) / 2);
        int gy = bodyTop + Math.max(0, (gridBoxH - gridPxH) / 2);

        g.fill(gx - 3, gy - 3, gx + gridPxW + 3, gy + gridPxH + 3, 0xFF060B14);
        g.outline(gx - 3, gy - 3, gridPxW + 6, gridPxH + 6, 0xFF1E293B);

        Map<Character, Integer> counts = new LinkedHashMap<>();
        HoveredLegend hoveredEntry = HoveredLegend.None.INSTANCE;

        for (int r = 0; r < gridH; r++) {
            for (int c = 0; c < gridW; c++) {
                char chCode = rows[r].charAt(c);
                int x = gx + c * cell;
                int y = gy + r * cell;
                boolean hov = inRect(mouseX, mouseY, x, y, cell, cell);

                int cellBg = 0xFF0F172A;
                int cellBorder = hov ? 0xFF67E8F9 : 0xFF1E293B;
                if (chCode == '_') {
                    cellBg = 0xFF0B2536;
                    cellBorder = hov ? 0xFF67E8F9 : 0xFF0EA5E9;
                } else if (chCode == 'W') {
                    cellBg = 0xFF0C3B66;
                }
                g.fill(x + 1, y + 1, x + cell - 1, y + cell - 1, cellBg);
                g.outline(x, y, cell, cell, cellBorder);

                if (legend.get(chCode) instanceof LegendEntry le) {
                    counts.merge(chCode, 1, Integer::sum);
                    if (!le.icon().isEmpty()) {
                        if (cell >= 16) {
                            int off = (cell - 16) / 2;
                            g.item(le.icon(), x + off, y + off);
                        } else {
                            g.centeredText(this.font, String.valueOf(chCode), x + cell / 2, y + Math.max(1, (cell - 8) / 2), 0xFFE2E8F0);
                        }
                    } else if (chCode == '_') {
                        g.centeredText(this.font, cell >= 16 ? "AIR" : "_", x + cell / 2, y + Math.max(1, (cell - 8) / 2), 0xFF38BDF8);
                    }
                    if (hov) {
                        hoveredEntry = new HoveredLegend.Found(le);
                    }
                }
            }
        }

        int legX = cx + gridBoxW + 18;
        int legY = bodyTop;
        int legW = Math.max(100, cw - gridBoxW - 26);
        int matListY = legY + 13;
        int matListH = Math.max(19, bodyH - 15);
        int visibleMatRows = Math.max(1, matListH / 19);
        int totalMats = counts.size();
        this.materialsMaxScroll = Math.max(0, totalMats - visibleMatRows);
        this.materialsScroll = Math.max(0, Math.min(this.materialsScroll, this.materialsMaxScroll));
        this.legAreaX = legX;
        this.legAreaY = legY;
        this.legAreaW = legW;
        this.legAreaH = bodyH;

        String matHeader = materialsMaxScroll > 0
                ? "Layer Materials (" + (materialsScroll + 1) + "-" + Math.min(totalMats, materialsScroll + visibleMatRows) + "/" + totalMats + "):"
                : "Layer Materials:";
        g.text(this.font, matHeader, legX, legY, 0xFF94A3B8);

        int textMaxW = materialsMaxScroll > 0 ? legW - 28 : legW - 20;
        int idx = 0;
        int drawn = 0;
        for (Map.Entry<Character, Integer> e : counts.entrySet()) {
            if (idx++ < materialsScroll) continue;
            if (drawn >= visibleMatRows) break;
            if (!(legend.get(e.getKey()) instanceof LegendEntry le)) continue;
            int ly = matListY + drawn * 19;
            if (!le.icon().isEmpty()) {
                g.item(le.icon(), legX, ly);
            } else {
                g.fill(legX + 1, ly + 1, legX + 15, ly + 15, 0xFF0B2536);
                g.outline(legX + 1, ly + 1, 14, 14, 0xFF0EA5E9);
            }
            String label = e.getValue() + "x " + le.name();
            g.text(this.font, fit(label, textMaxW), legX + 19, ly + 4, 0xFFE2E8F0);
            if (inRect(mouseX, mouseY, legX, ly, legW - 6, 18)) {
                hoveredEntry = new HoveredLegend.Found(le);
            }
            drawn++;
        }
        if (materialsMaxScroll > 0) {
            int sbX = legX + legW - 5;
            int sbH = Math.max(19, visibleMatRows * 19);
            g.fill(sbX, matListY, sbX + 4, matListY + sbH, 0xFF0F172A);
            int thumbH = Math.max(10, (sbH * visibleMatRows) / totalMats);
            int thumbY = matListY + ((sbH - thumbH) * materialsScroll) / Math.max(1, materialsMaxScroll);
            g.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF22D3EE);
        }

        int noteY = cy + ch - noteH - 4;
        int noteBoxW = cw - 16;
        int noteTextW = noteBoxW - 18;
        this.noteAreaX = cx + 8;
        this.noteAreaY = noteY;
        this.noteAreaW = noteBoxW;
        this.noteAreaH = noteH - 1;
        g.fill(noteAreaX, noteY, noteAreaX + noteBoxW, noteY + noteAreaH, 0xFF0F172A);
        g.outline(noteAreaX, noteY, noteBoxW, noteAreaH, 0xFF1E293B);

        String hintLine = isCreativePlayer()
                ? "Tool: R-Click block to place/move | L-Click: rotate | Shift+R-Click: size | Alt+Scroll: nudge | Instant Build pastes at hologram"
                : "Tool: R-Click block to place/move | L-Click: rotate | Shift+R-Click: size | Alt+Scroll: nudge | Ctrl+Scroll: layer";
        int visibleNoteLines = Math.max(1, (noteAreaH - 6) / 10);
        java.util.ArrayList<net.minecraft.util.FormattedCharSequence> seqLines = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> seqColors = new java.util.ArrayList<>();
        for (int i = 0; i < layer.notes().length; i++) {
            int col = i == 0 ? 0xFFE2E8F0 : 0xFF94A3B8;
            for (var seq : this.font.split(Component.literal(layer.notes()[i]), noteTextW)) {
                seqLines.add(seq);
                seqColors.add(col);
            }
        }
        for (var seq : this.font.split(Component.literal(hintLine), noteTextW)) {
            seqLines.add(seq);
            seqColors.add(0xFF38BDF8);
        }
        this.notesMaxScroll = Math.max(0, seqLines.size() - visibleNoteLines);
        this.notesScroll = Math.max(0, Math.min(this.notesScroll, this.notesMaxScroll));
        for (int i = 0; i < visibleNoteLines && (notesScroll + i) < seqLines.size(); i++) {
            g.text(this.font, seqLines.get(notesScroll + i), noteAreaX + 6, noteY + 4 + i * 10, seqColors.get(notesScroll + i), false);
        }
        if (notesMaxScroll > 0) {
            int sbX = noteAreaX + noteBoxW - 6;
            int sbY = noteY + 3;
            int sbH = noteAreaH - 6;
            g.fill(sbX, sbY, sbX + 4, sbY + sbH, 0xFF060B14);
            int thumbH = Math.max(8, (sbH * visibleNoteLines) / seqLines.size());
            int thumbY = sbY + ((sbH - thumbH) * notesScroll) / Math.max(1, notesMaxScroll);
            g.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF38BDF8);
        }

        if (hoveredEntry instanceof HoveredLegend.Found(LegendEntry hovEntry)) {
            List<Component> tip = List.of(
                    Component.literal(hovEntry.name()).withStyle(ChatFormatting.AQUA),
                    Component.literal(hovEntry.hint()).withStyle(ChatFormatting.GRAY)
            );
            g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
        }
    }

    private sealed interface HoveredLegend {
        enum None implements HoveredLegend { INSTANCE }
        record Found(LegendEntry entry) implements HoveredLegend {}
    }

    private void renderMobSamples(GuiGraphicsExtractor g, int cx, int cy, int cw, int ch, int mouseX, int mouseY) {
        int rowsPerCol = Math.max(5, (ch - 52) / 28);
        int perPage = rowsPerCol * 2;
        int totalPages = Math.max(1, (sampleRows.size() + perPage - 1) / perPage);
        if (samplePage >= totalPages) samplePage = 0;

        g.text(this.font, "Mob Bio-Samples (" + (samplePage + 1) + "/" + totalPages + ")", cx + 8, cy + 7, 0xFF67E8F9);
        drawMiniBtn(g, cx + cw - 52, cy + 4, 20, 14, "<", mouseX, mouseY, samplePage > 0);
        drawMiniBtn(g, cx + cw - 28, cy + 4, 20, 14, ">", mouseX, mouseY, samplePage < totalPages - 1);

        int start = samplePage * perPage;
        int colW = (cw - 22) / 2;
        for (int i = 0; i < perPage && start + i < sampleRows.size(); i++) {
            MobSampleRow row = sampleRows.get(start + i);
            int col = i % 2;
            int r = i / 2;
            int rx = cx + 8 + col * (colW + 6);
            int ry = cy + 24 + r * 28;
            g.fill(rx, ry, rx + colW, ry + 24, 0xFF0F172A);
            g.outline(rx, ry, colW, 24, 0xFF1E293B);
            g.item(row.icon(), rx + 3, ry + 4);
            g.text(this.font, row.mob(), rx + 22, ry + 3, 0xFF7DD3FC);
            g.text(this.font, fit(row.sample(), colW - 25), rx + 22, ry + 13, 0xFFCBD5E1);
        }

        g.text(this.font, fit("Tip: Use a Bio-Swab on any living mob, or collect drops/ambient shedding!", cw - 16),
                cx + 8, cy + ch - 15, 0xFF94A3B8);
    }

    private void drawMiniBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my, boolean enabled) {
        boolean hov = enabled && inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, !enabled ? 0xFF0F172A : (hov ? 0xFF0E7490 : 0xFF1E293B));
        g.outline(x, y, w, h, !enabled ? 0xFF1E293B : (hov ? 0xFF67E8F9 : 0xFF334155));
        g.centeredText(this.font, label, x + w / 2, y + 3, enabled ? 0xFFFFFFFF : 0xFF475569);
    }

    private void drawStyledBtn(GuiGraphicsExtractor g, Rect r, String label, int mx, int my, int bg, int hoverBg, int border) {
        boolean hov = inRect(mx, my, r.x, r.y, r.w, r.h);
        g.fill(r.x, r.y, r.x + r.w, r.y + r.h, hov ? hoverBg : bg);
        g.outline(r.x, r.y, r.w, r.h, border);
        g.centeredText(this.font, label, r.x + r.w / 2, r.y + (r.h - 8) / 2, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        Layout lay = computeLayout();

        if (inRect(mx, my, lay.x0 + lay.panelW - 48, lay.y0 + 4, 26, 14)) {
            Minecraft.getInstance().setScreenAndShow(new BioSpliceConfigScreen(this));
            return true;
        }
        if (inRect(mx, my, lay.x0 + lay.panelW - 18, lay.y0 + 4, 14, 14)) {
            onClose();
            return true;
        }

        int step = Math.min(TAB_STEP, Math.max(15, (lay.panelH - 44) / Math.max(1, tabLabels.size())));
        int tabH = Math.max(13, step - 2);
        for (int i = 0; i < tabLabels.size(); i++) {
            int ty = lay.sideY + 4 + i * step;
            if (inRect(mx, my, lay.sideX + 3, ty, lay.sidebarW - 6, tabH)) {
                activeTab = i;
                activeLayer = 0;
                return true;
            }
        }

        if (activeTab >= 1 && activeTab <= blueprints.size()) {
            BlueprintEntry entry = blueprints.get(activeTab - 1);
            int vIdx = variantIndexFor(entry);
            BlueprintVariant variant = entry.variantAt(vIdx);
            int count = variant.layers().size();

            if (inRect(mx, my, lay.cx + lay.cw - 52, lay.cy + 4, 20, 14) && activeLayer > 0) {
                activeLayer--;
                return true;
            }
            if (inRect(mx, my, lay.cx + lay.cw - 28, lay.cy + 4, 20, 14) && activeLayer < count - 1) {
                activeLayer++;
                return true;
            }

            ActionBarRects bar = computeActionBar(entry, lay.cx, lay.cy, lay.cw);
            if (bar.toolBtn.contains(mx, my)) {
                if (BlueprintHologramRenderer.isBlueprintSelected(entry.id())) {
                    BlueprintHologramRenderer.clear();
                } else {
                    Minecraft mc = Minecraft.getInstance();
                    Direction facing = mc.player instanceof LocalPlayer ? mc.player.getDirection() : Direction.NORTH;
                    BlueprintHologramRenderer.armBlueprint(entry.id(), vIdx, facing);
                    onClose();
                }
                return true;
            }

            if (bar.sizeBtn.w > 0 && bar.sizeBtn.contains(mx, my)) {
                int nextIdx = Math.floorMod(vIdx + 1, entry.variants().size());
                selectedVariants.put(entry.id(), nextIdx);
                activeLayer = 0;
                BlueprintHologramRenderer.updateVariantIfSelected(entry.id(), nextIdx);
                return true;
            }

            if (bar.rotateBtn.w > 0 && bar.rotateBtn.contains(mx, my)) {
                BlueprintHologramRenderer.rotateClockwise();
                return true;
            }

            if (bar.buildBtn.w > 0 && bar.buildBtn.contains(mx, my)) {
                BlueprintHologramRenderer.requestCreativeInstantBuild(Minecraft.getInstance(), entry.id(), vIdx);
                onClose();
                return true;
            }

            int pillY = lay.cy + 45;
            int pillW = Math.min(24, Math.max(18, (lay.cw - 20) / Math.max(1, count) - 3));
            for (int i = 0; i < count; i++) {
                int px = lay.cx + 8 + i * (pillW + 3);
                if (inRect(mx, my, px, pillY, pillW, 13)) {
                    activeLayer = i;
                    return true;
                }
            }
        } else if (activeTab == blueprints.size() + 1) {
            int rowsPerCol = Math.max(5, (lay.ch - 52) / 28);
            int perPage = rowsPerCol * 2;
            int totalPages = Math.max(1, (sampleRows.size() + perPage - 1) / perPage);
            if (inRect(mx, my, lay.cx + lay.cw - 52, lay.cy + 4, 20, 14) && samplePage > 0) {
                samplePage--;
                return true;
            }
            if (inRect(mx, my, lay.cx + lay.cw - 28, lay.cy + 4, 20, 14) && samplePage < totalPages - 1) {
                samplePage++;
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private String fit(String s, int maxW) {
        if (this.font.width(s) <= maxW) return s;
        return this.font.plainSubstrByWidth(s, Math.max(10, maxW - 6)) + "...";
    }

    private record Rect(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return w > 0 && h > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record ActionBarRects(Rect toolBtn, Rect sizeBtn, Rect rotateBtn, Rect buildBtn) {}

    private record Layout(int x0, int y0, int panelW, int panelH, int sidebarW, int sideX, int sideY, int cx, int cy, int cw, int ch) {}

    private record LegendEntry(ItemStack icon, String name, String hint) {}

    private record MobSampleRow(String mob, ItemStack icon, String sample) {}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (activeTab >= 1 && activeTab <= blueprints.size() && scrollY != 0) {
            int delta = scrollY > 0 ? -1 : 1;
            if (inRect((int) mouseX, (int) mouseY, noteAreaX, noteAreaY, noteAreaW, noteAreaH) && notesMaxScroll > 0) {
                notesScroll = Math.max(0, Math.min(notesMaxScroll, notesScroll + delta));
                return true;
            }
            if (inRect((int) mouseX, (int) mouseY, legAreaX, legAreaY, legAreaW, legAreaH) && materialsMaxScroll > 0) {
                materialsScroll = Math.max(0, Math.min(materialsMaxScroll, materialsScroll + delta));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
