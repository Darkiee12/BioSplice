package dev.biosplice.client.screen;

import net.minecraft.client.player.LocalPlayer;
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
        super(Component.literal("BioSplice Field Manual"));
        initLegend();
        tabLabels.add("Overview");
        for (BlueprintEntry entry : blueprints) {
            tabLabels.add(entry.tabLabel());
        }
        tabLabels.add("Mob Samples");
        initSamples();
    }

    private void initLegend() {
        legend.put('C', new LegendEntry(new ItemStack(BioSpliceRegistries.LAB_CASING_BLOCK), "Alloy Casing", "Interchangeable with Reinforced Glass anywhere on the chamber hull."));
        legend.put('G', new LegendEntry(new ItemStack(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK), "Reinforced Glass / Pane", "Use Reinforced Glass Panes for walls and Reinforced Glass blocks for roofs or floors."));
        legend.put('D', new LegendEntry(new ItemStack(BioSpliceRegistries.AIRLOCK_DOOR_BLOCK), "Sealed Airlock Door", "Modular 1x1 connectable door. Tile any size (2x2, 3x3, 3x4) for large mobs."));
        legend.put('O', new LegendEntry(new ItemStack(BioSpliceRegistries.TRANSFORMATION_POD_BLOCK), "Chamber Controller", "Place in any chamber wall facing outward. Runs full morphs and Egg-Stage mode."));
        legend.put('A', new LegendEntry(new ItemStack(BioSpliceRegistries.RESTRAINT_ARM_BLOCK), "Articulated Arm", "4 required. Flush wall-mount arms extending inward with fluid pulses."));
        legend.put('H', new LegendEntry(new ItemStack(BioSpliceRegistries.STASIS_HELMET_RIG_BLOCK), "Overhead Stasis Rig", "1 required. Hang below ceiling center or embed inside the ceiling."));
        legend.put('P', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_PIPE_BLOCK), "Fluid Conduit", "Connects external Intake Pump to chamber ports, Vessel Sterilizer, or Genome Extractor."));
        legend.put('U', new LegendEntry(new ItemStack(BioSpliceRegistries.FLUID_PUMP_BLOCK), "Intake Pump", "Place touching Water outside the hull and wire via Fluid Conduit."));
        legend.put('E', new LegendEntry(new ItemStack(BioSpliceRegistries.DNA_ANALYZER_BLOCK), "Genome Extractor", "Base unit. Hoppers: top or side vials, bottom finished DNA Vial."));
        legend.put('B', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_INTAKE_PORT_BLOCK), "Intake Press Port", "Crushes mob samples into titration droplets for the Genome Extractor below."));
        legend.put('S', new LegendEntry(new ItemStack(BioSpliceRegistries.DNA_SPLICER_BLOCK), "Sequence Splicer", "Splices Origin and Target DNA, or refines 2 matching vials for higher purity."));
        legend.put('V', new LegendEntry(new ItemStack(BioSpliceRegistries.VIAL_PURIFIER_BLOCK), "Vessel Sterilizer", "Top: any vial to recycle. Side: water or Fluid Conduit. Bottom: Empty Sample Vials."));
        legend.put('X', new LegendEntry(new ItemStack(BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK), "Heme Sampling Rig", "Insert Empty Sample Vial and Shift+Click for Human DNA, or pipe to Replicator Core."));
        legend.put('t', new LegendEntry(new ItemStack(BioSpliceRegistries.PERFUSION_TUBING_BLOCK), "Perfusion Line", "Glass conduit carrying Saline, Blood, or Lysate between wet-lab blocks."));
        legend.put('r', new LegendEntry(new ItemStack(BioSpliceRegistries.PERFUSION_RESERVOIR_BLOCK), "Coolant Reservoir", "Stores up to 16 units of Saline or Blood for the Replicator Core."));
        legend.put('F', new LegendEntry(new ItemStack(BioSpliceRegistries.CRYO_FREEZER_BLOCK), "Cryo-Storage Unit", "Freezes Human and Spliced DNA Vials to stop decay. Hoppers: top vials, side ice."));
        legend.put('M', new LegendEntry(new ItemStack(BioSpliceRegistries.LAB_MONITOR_BLOCK), "Telemetry Monitor", "Links to Chambers, Trait Chambers, Genome Extractors, and Optical Cameras via Fluid Conduit."));
        legend.put('K', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BLOCK), "Conveyor Controller", "Side console on deck (Y+1) facing front. Load vials and collect DNA."));
        legend.put('R', new LegendEntry(new ItemStack(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK), "Dissolution Core", "Center floor pad inside the 5x6x4 booth. Hydraulic presses operate above it."));
        legend.put('T', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK), "Transfer Conveyor", "3 in line leading into Dissolution Core. Carries subjects into the booth."));
        legend.put('I', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK), "Specimen Intake Gate", "Front entrance of the conveyor with stepped ramp."));
        legend.put('L', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_EMITTER_ARM_BLOCK), "Emitter Arm", "2 required (left and right inside the booth at Y+1). Fires dissolution beams."));
        legend.put('N', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BLOCK), "Synthesis Controller", "Flush front-center of the 9x5x6 Twin-Chamber Synthesis assembly."));
        legend.put('Z', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_LINK_ROUTER_BLOCK), "Signal Link Router", "Indoor uplink receiver. Bridges rooftop Phased-Array Uplink to the Replicator Core."));
        legend.put('Y', new LegendEntry(new ItemStack(BioSpliceRegistries.UPLINK_DISH_BLOCK), "Phased-Array Uplink", "Rooftop dish requiring clear sky; links within 12 horizontal and 32 vertical of Signal Link Router."));
        legend.put('v', new LegendEntry(new ItemStack(BioSpliceRegistries.CLONE_VAT_CONTROLLER_BLOCK), "Replicator Core", "Front-center of the 5x6x5 base. Use Assembly Hammer to seal curved glass."));
        legend.put('k', new LegendEntry(new ItemStack(BioSpliceRegistries.CLONE_VAT_INTAKE_BLOCK), "Modular Intake Port", "Hull port for external Fluid Conduit and Intake Pump or hopper reagents."));
        legend.put('s', new LegendEntry(new ItemStack(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK), "Reinforced or Stained Glass", "Forms the 3-tall vat walls. Use Assembly Hammer on Replicator Core to seal."));
        legend.put('d', new LegendEntry(new ItemStack(BioSpliceRegistries.DRONE_STATION_CORE_BLOCK), "Drone Dock Core", "Use Assembly Hammer to lock 3x1x3 pad. Click with Spliced DNA Vial to task or empty hand for GUI."));
        legend.put('y', new LegendEntry(new ItemStack(BioSpliceRegistries.DRONE_SUPPLY_BAY_BLOCK), "Cargo Supply Bay", "Staging bay for potions, vials, and recovered gear."));
        legend.put('g', new LegendEntry(new ItemStack(BioSpliceRegistries.GENE_SCULPTOR_BLOCK), "Trait Controller", "Swap into any modular Chamber wall in place of Chamber Controller for trait splicing."));
        legend.put('W', new LegendEntry(new ItemStack(Items.WATER_BUCKET), "Water Source", "Place at least 1 Water block touching the external Intake Pump."));
        legend.put('_', new LegendEntry(ItemStack.EMPTY, "Open Air", "Keep empty air. Chamber interior, vials, and subjects occupy this space."));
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
        sampleRows.add(new MobSampleRow("Player", new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE), "Heme Sampling Rig / Blood Syringe"));
    }

    private Layout computeLayout() {
        int margin = 12;
        int panelW = Math.max(360, this.width - margin * 2);
        int panelH = Math.max(220, this.height - margin * 2);
        int x0 = (this.width - panelW) / 2;
        int y0 = (this.height - panelH) / 2;
        int sidebarW = Math.max(108, Math.min(138, panelW / 5));
        int sideX = x0 + 1;
        int sideY = y0 + 25;
        int cx = sideX + sidebarW + 1;
        int cy = sideY;
        int cw = panelW - sidebarW - 3;
        int ch = panelH - 26;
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

        g.fill(0, 0, this.width, this.height, 0x99020617);
        g.fill(lay.x0, lay.y0, lay.x0 + lay.panelW, lay.y0 + lay.panelH, 0xF50B1220);
        g.outline(lay.x0, lay.y0, lay.panelW, lay.panelH, 0xFF1E293B);

        g.fill(lay.x0 + 1, lay.y0 + 1, lay.x0 + lay.panelW - 1, lay.y0 + 24, 0xFF0F172A);
        g.fill(lay.x0 + 1, lay.y0 + 24, lay.x0 + lay.panelW - 1, lay.y0 + 25, 0xFF1E293B);

        g.item(new ItemStack(BioSpliceRegistries.LAB_MANUAL), lay.x0 + 7, lay.y0 + 4);
        String headerTitle = "BioSplice Field Manual";
        g.text(this.font, headerTitle, lay.x0 + 27, lay.y0 + 8, 0xFFF1F5F9);

        int closeW = 16;
        int closeX = lay.x0 + lay.panelW - closeW - 6;
        int closeY = lay.y0 + 4;
        int cfgW = 50;
        int cfgX = closeX - cfgW - 4;
        int cfgY = lay.y0 + 4;

        if (BlueprintHologramRenderer.isActive()) {
            String activeLabel = "Active: " + BlueprintHologramRenderer.activeTitle();
            int titleRight = lay.x0 + 27 + this.font.width(headerTitle) + 14;
            int availW = cfgX - titleRight - 10;
            if (availW > 40) {
                String fitted = fit(activeLabel, availW);
                int ax = cfgX - 10 - this.font.width(fitted);
                g.text(this.font, fitted, ax, lay.y0 + 8, 0xFF38BDF8);
            }
        }

        boolean cfgHover = inRect(mouseX, mouseY, cfgX, cfgY, cfgW, 16);
        g.fill(cfgX, cfgY, cfgX + cfgW, cfgY + 16, cfgHover ? 0xFF1E293B : 0xFF152033);
        g.centeredText(this.font, "Settings", cfgX + cfgW / 2, cfgY + 4, cfgHover ? 0xFFFFFFFF : 0xFFCBD5E1);

        boolean closeHover = inRect(mouseX, mouseY, closeX, closeY, closeW, 16);
        g.fill(closeX, closeY, closeX + closeW, closeY + 16, closeHover ? 0xFF991B1B : 0xFF152033);
        g.centeredText(this.font, "X", closeX + closeW / 2, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFFCBD5E1);

        g.fill(lay.sideX, lay.sideY, lay.sideX + lay.sidebarW, lay.y0 + lay.panelH - 1, 0xFF09101D);
        g.fill(lay.sideX + lay.sidebarW, lay.sideY, lay.sideX + lay.sidebarW + 1, lay.y0 + lay.panelH - 1, 0xFF1E293B);

        int step = Math.min(TAB_STEP, Math.max(15, (lay.ch - 10) / Math.max(1, tabLabels.size())));
        int tabH = Math.max(13, step - 2);
        for (int i = 0; i < tabLabels.size(); i++) {
            int ty = lay.sideY + 5 + i * step;
            boolean selected = (i == activeTab);
            boolean hover = inRect(mouseX, mouseY, lay.sideX + 4, ty, lay.sidebarW - 8, tabH);
            if (selected) {
                g.fill(lay.sideX + 4, ty, lay.sideX + lay.sidebarW - 4, ty + tabH, 0xFF164E63);
            } else if (hover) {
                g.fill(lay.sideX + 4, ty, lay.sideX + lay.sidebarW - 4, ty + tabH, 0xFF132033);
            }
            boolean isArmedBlueprint = i >= 1 && i <= blueprints.size()
                    && BlueprintHologramRenderer.isBlueprintSelected(blueprints.get(i - 1).id());
            String label = tabLabels.get(i);
            int textColor = selected ? 0xFFFFFFFF : (isArmedBlueprint ? 0xFF38BDF8 : 0xFFCBD5E1);
            g.text(this.font, fit(label, lay.sidebarW - 18), lay.sideX + 10, ty + Math.max(2, (tabH - 8) / 2), textColor);
        }

        if (activeTab == 0) {
            renderOverview(g, lay.cx, lay.cy, lay.cw, lay.ch);
        } else if (activeTab >= 1 && activeTab <= blueprints.size()) {
            renderBlueprint(g, blueprints.get(activeTab - 1), lay.cx, lay.cy, lay.cw, lay.ch, mouseX, mouseY);
        } else {
            renderMobSamples(g, lay.cx, lay.cy, lay.cw, lay.ch, mouseX, mouseY);
        }
    }

    private void renderOverview(GuiGraphicsExtractor g, int cx, int cy, int cw, int ch) {
        int pad = 12;
        g.text(this.font, "Workflow", cx + pad, cy + 10, 0xFFF1F5F9);

        Object[][] steps = {
                {new ItemStack(BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK), "1. Sample your DNA", "Load Empty Sample Vial into Heme Sampling Rig and Shift+Right-Click."},
                {new ItemStack(BioSpliceRegistries.DNA_ANALYZER_BLOCK), "2. Extract mob DNA", "Place Intake Press Port 2 blocks above Genome Extractor with open air between."},
                {new ItemStack(BioSpliceRegistries.DNA_SPLICER_BLOCK), "3. Splice and freeze", "Combine Origin and Target DNA in Sequence Splicer. Store in Cryo-Storage Unit."},
                {new ItemStack(BioSpliceRegistries.TRANSFORMATION_POD_BLOCK), "4. Build a Morph Chamber", "Enclose 5x5x5 to 11x11x11 shell with Sealed Airlock Door, 4 Articulated Arms, Overhead Stasis Rig, and Intake Pump."},
                {new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL), "5. Start transformation", "Load Spliced DNA Vial in Chamber Controller, step inside, and press Start."}
        };

        int controlsH = 48;
        int availStepH = ch - 30 - controlsH - 12;
        int rowH = Math.min(34, Math.max(24, availStepH / steps.length));
        for (int i = 0; i < steps.length; i++) {
            int ry = cy + 26 + i * rowH;
            g.item((ItemStack) steps[i][0], cx + pad, ry + Math.max(2, (rowH - 16) / 2));
            g.text(this.font, (String) steps[i][1], cx + pad + 24, ry + 3, 0xFFE2E8F0);
            g.text(this.font, fit((String) steps[i][2], cw - pad * 2 - 26), cx + pad + 24, ry + 14, 0xFF94A3B8);
        }

        int footerY = cy + ch - controlsH - 4;
        g.fill(cx + pad, footerY, cx + cw - pad, footerY + 1, 0xFF1E293B);
        g.text(this.font, "Hologram Controls", cx + pad, footerY + 7, 0xFFE2E8F0);
        int colW = (cw - pad * 2 - 12) / 2;
        int col2X = cx + pad + colW + 12;
        g.text(this.font, fit("Right-click block: place or move", colW), cx + pad, footerY + 20, 0xFF94A3B8);
        g.text(this.font, fit("Left-click: rotate", colW), col2X, footerY + 20, 0xFF94A3B8);
        g.text(this.font, fit("Shift+Right-click: cycle size", colW), cx + pad, footerY + 32, 0xFF94A3B8);
        g.text(this.font, fit("Alt+Scroll: nudge   Ctrl+Scroll: slice layer", colW), col2X, footerY + 32, 0xFF94A3B8);
    }

    private ActionBarRects computeActionBar(BlueprintEntry entry, int cx, int cy, int cw) {
        int barY = cy + 26;
        int h = 16;
        int x = cx + 10;

        int toolW = 92;
        Rect toolBtn = new Rect(x, barY, toolW, h);
        x += toolW + 6;

        Rect sizeBtn = new Rect(0, 0, 0, 0);
        if (entry.hasMultipleSizes()) {
            int sizeW = 78;
            sizeBtn = new Rect(x, barY, sizeW, h);
            x += sizeW + 6;
        }

        Rect rotateBtn = new Rect(0, 0, 0, 0);
        if (BlueprintHologramRenderer.isBlueprintSelected(entry.id())) {
            int rotW = 66;
            rotateBtn = new Rect(x, barY, rotW, h);
        }

        return new ActionBarRects(toolBtn, sizeBtn, rotateBtn);
    }

    private void renderBlueprint(GuiGraphicsExtractor g, BlueprintEntry entry, int cx, int cy, int cw, int ch, int mouseX, int mouseY) {
        int vIdx = variantIndexFor(entry);
        BlueprintVariant variant = entry.variantAt(vIdx);
        int layerCount = variant.layers().size();
        if (activeLayer >= layerCount) activeLayer = 0;
        BlueprintLayer layer = variant.layers().get(activeLayer);

        g.text(this.font, fit(variant.title() + " — " + layer.title(), cw - 72), cx + 10, cy + 8, 0xFFF1F5F9);

        int prevX = cx + cw - 54;
        int nextX = cx + cw - 30;
        int btnY = cy + 5;
        drawMiniBtn(g, prevX, btnY, 20, 16, "<", mouseX, mouseY, activeLayer > 0);
        drawMiniBtn(g, nextX, btnY, 20, 16, ">", mouseX, mouseY, activeLayer < layerCount - 1);

        ActionBarRects bar = computeActionBar(entry, cx, cy, cw);
        boolean isSelected = BlueprintHologramRenderer.isBlueprintSelected(entry.id());
        drawFlatBtn(
                g, bar.toolBtn,
                isSelected ? "Clear Hologram" : "Place Hologram",
                mouseX, mouseY,
                isSelected ? 0xFF991B1B : 0xFF0E7490,
                isSelected ? 0xFFB91C1C : 0xFF0891B2,
                0xFFFFFFFF
        );

        if (bar.sizeBtn.w > 0) {
            drawFlatBtn(
                    g, bar.sizeBtn,
                    "Size: " + variant.sizeLabel(),
                    mouseX, mouseY,
                    0xFF152033, 0xFF1E293B, 0xFFE2E8F0
            );
        }

        if (bar.rotateBtn.w > 0) {
            String dirTag = BlueprintHologramRenderer.activeFacing().getName().toUpperCase(Locale.ROOT);
            drawFlatBtn(
                    g, bar.rotateBtn,
                    "Facing: " + dirTag.charAt(0),
                    mouseX, mouseY,
                    0xFF152033, 0xFF1E293B, 0xFFE2E8F0
            );
        }

        int pillY = cy + 48;
        int pillW = Math.min(24, Math.max(18, (cw - 24) / Math.max(1, layerCount) - 3));
        for (int i = 0; i < layerCount; i++) {
            int px = cx + 10 + i * (pillW + 3);
            if (px + pillW > cx + cw - 10) break;
            boolean sel = (i == activeLayer);
            boolean hov = inRect(mouseX, mouseY, px, pillY, pillW, 14);
            g.fill(px, pillY, px + pillW, pillY + 14, sel ? 0xFF164E63 : (hov ? 0xFF1E293B : 0xFF0F172A));
            g.centeredText(this.font, "L" + (i + 1), px + pillW / 2, pillY + 3, sel ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        int bodyTop = cy + 68;
        int noteH = 42;
        int bodyH = Math.max(72, ch - (bodyTop - cy) - noteH - 12);
        int gridBoxW = Math.max(120, Math.min(cw - 160, Math.min((int) (cw * 0.54), bodyH)));
        int gridBoxH = bodyH;

        String[] rows = layer.grid();
        int gridH = rows.length;
        int gridW = rows[0].length();
        int cell = BlueprintHologramMath.computeManualGridCellSize(gridW, gridH, gridBoxW - 8, gridBoxH - 8);
        int gridPxW = gridW * cell;
        int gridPxH = gridH * cell;
        int gx = cx + 10 + Math.max(0, (gridBoxW - gridPxW) / 2);
        int gy = bodyTop + Math.max(0, (gridBoxH - gridPxH) / 2);

        g.fill(gx - 2, gy - 2, gx + gridPxW + 2, gy + gridPxH + 2, 0xFF060B14);

        Map<Character, Integer> counts = new LinkedHashMap<>();
        HoveredLegend hoveredEntry = HoveredLegend.None.INSTANCE;

        for (int r = 0; r < gridH; r++) {
            for (int c = 0; c < gridW; c++) {
                char chCode = rows[r].charAt(c);
                int x = gx + c * cell;
                int y = gy + r * cell;
                boolean hov = inRect(mouseX, mouseY, x, y, cell, cell);

                int cellBg = 0xFF0F172A;
                if (chCode == '_') {
                    cellBg = 0xFF0B2536;
                } else if (chCode == 'W') {
                    cellBg = 0xFF0C3B66;
                }
                g.fill(x + 1, y + 1, x + cell - 1, y + cell - 1, cellBg);
                if (hov) {
                    g.outline(x, y, cell, cell, 0xFF67E8F9);
                }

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
        int legW = Math.max(100, cw - gridBoxW - 28);
        int matListY = legY + 14;
        int matListH = Math.max(19, bodyH - 16);
        int visibleMatRows = Math.max(1, matListH / 19);
        int totalMats = counts.size();
        this.materialsMaxScroll = Math.max(0, totalMats - visibleMatRows);
        this.materialsScroll = Math.max(0, Math.min(this.materialsScroll, this.materialsMaxScroll));
        this.legAreaX = legX;
        this.legAreaY = legY;
        this.legAreaW = legW;
        this.legAreaH = bodyH;

        String matHeader = materialsMaxScroll > 0
                ? "Materials (" + (materialsScroll + 1) + "-" + Math.min(totalMats, materialsScroll + visibleMatRows) + "/" + totalMats + ")"
                : "Materials";
        g.text(this.font, matHeader, legX, legY, 0xFF94A3B8);

        int textMaxW = materialsMaxScroll > 0 ? legW - 28 : legW - 20;
        int idx = 0;
        int drawn = 0;
        for (Map.Entry<Character, Integer> e : counts.entrySet()) {
            if (idx++ < materialsScroll) continue;
            if (drawn >= visibleMatRows) break;
            if (!(legend.get(e.getKey()) instanceof LegendEntry le)) continue;
            int ly = matListY + drawn * 19;
            if (inRect(mouseX, mouseY, legX, ly, legW - 6, 18)) {
                g.fill(legX - 2, ly - 1, legX + legW - 6, ly + 17, 0xFF132033);
                hoveredEntry = new HoveredLegend.Found(le);
            }
            if (!le.icon().isEmpty()) {
                g.item(le.icon(), legX, ly);
            } else {
                g.fill(legX + 1, ly + 1, legX + 15, ly + 15, 0xFF0B2536);
            }
            String label = e.getValue() + "x " + le.name();
            g.text(this.font, fit(label, textMaxW), legX + 20, ly + 4, 0xFFE2E8F0);
            drawn++;
        }
        if (materialsMaxScroll > 0) {
            int sbX = legX + legW - 4;
            int sbH = Math.max(19, visibleMatRows * 19);
            g.fill(sbX, matListY, sbX + 3, matListY + sbH, 0xFF0F172A);
            int thumbH = Math.max(10, (sbH * visibleMatRows) / totalMats);
            int thumbY = matListY + ((sbH - thumbH) * materialsScroll) / Math.max(1, materialsMaxScroll);
            g.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xFF38BDF8);
        }

        int noteY = cy + ch - noteH - 6;
        int noteBoxW = cw - 20;
        int noteTextW = noteBoxW - 14;
        this.noteAreaX = cx + 10;
        this.noteAreaY = noteY;
        this.noteAreaW = noteBoxW;
        this.noteAreaH = noteH;
        g.fill(noteAreaX, noteY, noteAreaX + noteBoxW, noteY + noteAreaH, 0xFF0F172A);

        int visibleNoteLines = Math.max(1, (noteAreaH - 8) / 10);
        ArrayList<net.minecraft.util.FormattedCharSequence> seqLines = new ArrayList<>();
        ArrayList<Integer> seqColors = new ArrayList<>();
        for (int i = 0; i < layer.notes().length; i++) {
            int col = i == 0 ? 0xFFE2E8F0 : 0xFF94A3B8;
            for (var seq : this.font.split(Component.literal(layer.notes()[i]), noteTextW)) {
                seqLines.add(seq);
                seqColors.add(col);
            }
        }
        this.notesMaxScroll = Math.max(0, seqLines.size() - visibleNoteLines);
        this.notesScroll = Math.max(0, Math.min(this.notesScroll, this.notesMaxScroll));
        for (int i = 0; i < visibleNoteLines && (notesScroll + i) < seqLines.size(); i++) {
            g.text(this.font, seqLines.get(notesScroll + i), noteAreaX + 8, noteY + 5 + i * 10, seqColors.get(notesScroll + i), false);
        }
        if (notesMaxScroll > 0) {
            int sbX = noteAreaX + noteBoxW - 5;
            int sbY = noteY + 4;
            int sbH = noteAreaH - 8;
            g.fill(sbX, sbY, sbX + 3, sbY + sbH, 0xFF060B14);
            int thumbH = Math.max(8, (sbH * visibleNoteLines) / seqLines.size());
            int thumbY = sbY + ((sbH - thumbH) * notesScroll) / Math.max(1, notesMaxScroll);
            g.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xFF38BDF8);
        }

        if (bar.toolBtn.contains(mouseX, mouseY)) {
            List<Component> tip = isCreativePlayer()
                    ? List.of(
                            Component.literal("Right-click block to place or move").withStyle(ChatFormatting.GRAY),
                            Component.literal("Left-click to rotate, Shift+Right-click to resize").withStyle(ChatFormatting.GRAY),
                            Component.literal("Creative Assembly Hammer: right-click hologram to build").withStyle(ChatFormatting.AQUA)
                    )
                    : List.of(
                            Component.literal("Right-click block to place or move").withStyle(ChatFormatting.GRAY),
                            Component.literal("Left-click to rotate, Shift+Right-click to resize").withStyle(ChatFormatting.GRAY),
                            Component.literal("Alt+Scroll to nudge, Ctrl+Scroll to slice layer").withStyle(ChatFormatting.GRAY)
                    );
            g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
        } else if (hoveredEntry instanceof HoveredLegend.Found(LegendEntry hovEntry)) {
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
        int rowsPerCol = Math.max(5, (ch - 54) / 28);
        int perPage = rowsPerCol * 2;
        int totalPages = Math.max(1, (sampleRows.size() + perPage - 1) / perPage);
        if (samplePage >= totalPages) samplePage = 0;

        g.text(this.font, "Mob Samples (" + (samplePage + 1) + "/" + totalPages + ")", cx + 10, cy + 8, 0xFFF1F5F9);
        drawMiniBtn(g, cx + cw - 54, cy + 5, 20, 16, "<", mouseX, mouseY, samplePage > 0);
        drawMiniBtn(g, cx + cw - 30, cy + 5, 20, 16, ">", mouseX, mouseY, samplePage < totalPages - 1);

        int start = samplePage * perPage;
        int colW = (cw - 26) / 2;
        for (int i = 0; i < perPage && start + i < sampleRows.size(); i++) {
            MobSampleRow row = sampleRows.get(start + i);
            int col = i % 2;
            int r = i / 2;
            int rx = cx + 10 + col * (colW + 6);
            int ry = cy + 26 + r * 28;
            g.fill(rx, ry, rx + colW, ry + 24, 0xFF0F172A);
            g.item(row.icon(), rx + 4, ry + 4);
            g.text(this.font, row.mob(), rx + 24, ry + 3, 0xFFE2E8F0);
            g.text(this.font, fit(row.sample(), colW - 28), rx + 24, ry + 13, 0xFF94A3B8);
        }

        g.text(this.font, fit("Use a Sterile Swab on any mob, or collect mob drops.", cw - 20),
                cx + 10, cy + ch - 14, 0xFF94A3B8);
    }

    private void drawMiniBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my, boolean enabled) {
        boolean hov = enabled && inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, !enabled ? 0xFF0F172A : (hov ? 0xFF1E293B : 0xFF152033));
        g.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, enabled ? 0xFFE2E8F0 : 0xFF475569);
    }

    private void drawFlatBtn(GuiGraphicsExtractor g, Rect r, String label, int mx, int my, int bg, int hoverBg, int textColor) {
        boolean hov = inRect(mx, my, r.x, r.y, r.w, r.h);
        g.fill(r.x, r.y, r.x + r.w, r.y + r.h, hov ? hoverBg : bg);
        g.centeredText(this.font, label, r.x + r.w / 2, r.y + (r.h - 8) / 2, textColor);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        Layout lay = computeLayout();

        int closeW = 16;
        int closeX = lay.x0 + lay.panelW - closeW - 6;
        int closeY = lay.y0 + 4;
        int cfgW = 50;
        int cfgX = closeX - cfgW - 4;
        int cfgY = lay.y0 + 4;

        if (inRect(mx, my, cfgX, cfgY, cfgW, 16)) {
            Minecraft.getInstance().setScreenAndShow(new BioSpliceConfigScreen(this));
            return true;
        }
        if (inRect(mx, my, closeX, closeY, closeW, 16)) {
            onClose();
            return true;
        }

        int step = Math.min(TAB_STEP, Math.max(15, (lay.ch - 10) / Math.max(1, tabLabels.size())));
        int tabH = Math.max(13, step - 2);
        for (int i = 0; i < tabLabels.size(); i++) {
            int ty = lay.sideY + 5 + i * step;
            if (inRect(mx, my, lay.sideX + 4, ty, lay.sidebarW - 8, tabH)) {
                activeTab = i;
                activeLayer = 0;
                materialsScroll = 0;
                notesScroll = 0;
                return true;
            }
        }

        if (activeTab >= 1 && activeTab <= blueprints.size()) {
            BlueprintEntry entry = blueprints.get(activeTab - 1);
            int vIdx = variantIndexFor(entry);
            BlueprintVariant variant = entry.variantAt(vIdx);
            int count = variant.layers().size();

            if (inRect(mx, my, lay.cx + lay.cw - 54, lay.cy + 5, 20, 16) && activeLayer > 0) {
                activeLayer--;
                materialsScroll = 0;
                notesScroll = 0;
                return true;
            }
            if (inRect(mx, my, lay.cx + lay.cw - 30, lay.cy + 5, 20, 16) && activeLayer < count - 1) {
                activeLayer++;
                materialsScroll = 0;
                notesScroll = 0;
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
                materialsScroll = 0;
                notesScroll = 0;
                BlueprintHologramRenderer.updateVariantIfSelected(entry.id(), nextIdx);
                return true;
            }

            if (bar.rotateBtn.w > 0 && bar.rotateBtn.contains(mx, my)) {
                BlueprintHologramRenderer.rotateClockwise();
                return true;
            }

            int pillY = lay.cy + 48;
            int pillW = Math.min(24, Math.max(18, (lay.cw - 24) / Math.max(1, count) - 3));
            for (int i = 0; i < count; i++) {
                int px = lay.cx + 10 + i * (pillW + 3);
                if (inRect(mx, my, px, pillY, pillW, 14)) {
                    activeLayer = i;
                    materialsScroll = 0;
                    notesScroll = 0;
                    return true;
                }
            }
        } else if (activeTab == blueprints.size() + 1) {
            int rowsPerCol = Math.max(5, (lay.ch - 54) / 28);
            int perPage = rowsPerCol * 2;
            int totalPages = Math.max(1, (sampleRows.size() + perPage - 1) / perPage);
            if (inRect(mx, my, lay.cx + lay.cw - 54, lay.cy + 5, 20, 16) && samplePage > 0) {
                samplePage--;
                return true;
            }
            if (inRect(mx, my, lay.cx + lay.cw - 30, lay.cy + 5, 20, 16) && samplePage < totalPages - 1) {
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

    private record ActionBarRects(Rect toolBtn, Rect sizeBtn, Rect rotateBtn) {}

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
