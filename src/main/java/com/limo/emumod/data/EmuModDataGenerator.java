package com.limo.emumod.data;

import com.limo.emumod.registry.EmuBlocks;
import com.limo.emumod.registry.EmuItems;
import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricBlockLootSubProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Recipe;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class EmuModDataGenerator implements DataGeneratorEntrypoint {

    @Override
    public void onInitializeDataGenerator(FabricDataGenerator fabricDataGenerator) {
        FabricDataGenerator.Pack pack = fabricDataGenerator.createPack();
        pack.addProvider(EmuModBlockLootTableProvider::new);
        pack.addProvider(EmuModRecipeProvider::new);
    }

    private static class EmuModBlockLootTableProvider extends FabricBlockLootSubProvider {

        protected EmuModBlockLootTableProvider(FabricPackOutput packOutput, CompletableFuture<HolderLookup.Provider> registriesFuture) {
            super(packOutput, registriesFuture);
        }

        @Override
        public void generate() {
            dropSelf(EmuBlocks.NES);
            dropSelf(EmuBlocks.MONITOR);
            dropSelf(EmuBlocks.LARGE_TV);
        }
    }

    private static class EmuModRecipeProvider extends FabricRecipeProvider {

        public EmuModRecipeProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
            super(output, registriesFuture);
        }

        @Override
        protected @NonNull RecipeProvider createRecipeProvider(HolderLookup.@NonNull Provider registries, @NonNull BootstrapContext<Recipe<?>> recipes, @NonNull BootstrapContext<Advancement> advancements) {
            return new RecipeProvider(recipes, advancements) {
                @Override
                public void buildRecipes() {
                    shaped(RecipeCategory.REDSTONE, EmuItems.CARTRIDGE, 3)
                            .pattern("IPI")
                            .pattern("IPI")
                            .pattern("CCC")
                            .define('I', Items.IRON_INGOT)
                            .define('C', Items.COPPER_INGOT)
                            .define('P', Items.PAPER)
                            .unlockedBy(getHasName(Items.IRON_INGOT), has(Items.IRON_INGOT))
                            .save(output);

                    shapeless(RecipeCategory.REDSTONE, EmuItems.CABLE, 3)
                            .requires(Items.COPPER_INGOT, 3)
                            .requires(Items.REDSTONE, 2)
                            .unlockedBy(getHasName(Items.COPPER_INGOT), has(Items.COPPER_INGOT))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.NES_CONTROLLER)
                            .pattern("BBB")
                            .pattern("III")
                            .pattern("CRC")
                            .define('B', Items.STONE_BUTTON)
                            .define('I', Items.IRON_INGOT)
                            .define('C', Items.COPPER_INGOT)
                            .define('R', Items.REDSTONE)
                            .unlockedBy(getHasName(Items.IRON_INGOT), has(Items.IRON_INGOT))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.MONITOR)
                            .pattern("IGI")
                            .pattern("GGG")
                            .pattern("III")
                            .define('I', Items.IRON_INGOT)
                            .define('G', Items.GLASS_PANE)
                            .unlockedBy(getHasName(Items.IRON_INGOT), has(Items.IRON_INGOT))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.LARGE_TV)
                            .pattern("IGI")
                            .pattern("GMG")
                            .pattern("IGI")
                            .define('I', Items.IRON_INGOT)
                            .define('G', Items.GLASS_PANE)
                            .define('M', EmuItems.MONITOR)
                            .unlockedBy(getHasName(EmuItems.MONITOR), has(EmuItems.MONITOR))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.GAMEBOY)
                            .pattern("ICI")
                            .pattern("BPB")
                            .pattern("ICI")
                            .define('I', Items.IRON_INGOT)
                            .define('C', Items.COPPER_INGOT)
                            .define('B', Items.STONE_BUTTON)
                            .define('P', Items.GLASS_PANE)
                            .unlockedBy(getHasName(Items.IRON_INGOT), has(Items.IRON_INGOT))
                            .save(output);

                    shapeless(RecipeCategory.REDSTONE, EmuItems.GAMEBOY_COLOR)
                            .requires(EmuItems.GAMEBOY)
                            .requires(Items.DYE.red())
                            .requires(Items.DYE.green())
                            .requires(Items.DYE.blue())
                            .unlockedBy(getHasName(EmuItems.GAMEBOY), has(EmuItems.GAMEBOY))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.GAMEBOY_ADVANCE)
                            .pattern("RCR")
                            .pattern("IGI")
                            .pattern("RCR")
                            .define('I', Items.IRON_INGOT)
                            .define('C', Items.COPPER_INGOT)
                            .define('R', Items.REDSTONE)
                            .define('G', EmuItems.GAMEBOY_COLOR)
                            .unlockedBy(getHasName(EmuItems.GAMEBOY_COLOR), has(EmuItems.GAMEBOY_COLOR))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.GAME_GEAR)
                            .pattern("III")
                            .pattern("IPI")
                            .pattern("CRC")
                            .define('I', Items.IRON_INGOT)
                            .define('C', Items.COPPER_INGOT)
                            .define('R', Items.REDSTONE)
                            .define('P', Items.PAPER)
                            .unlockedBy(getHasName(Items.IRON_INGOT), has(Items.IRON_INGOT))
                            .save(output);

                    shaped(RecipeCategory.REDSTONE, EmuItems.NES)
                            .pattern("RIR")
                            .pattern("CCC")
                            .pattern("RIR")
                            .define('I', Items.IRON_INGOT)
                            .define('C', Items.COPPER_INGOT)
                            .define('R', Items.REDSTONE)
                            .unlockedBy(getHasName(Items.COPPER_INGOT), has(Items.COPPER_INGOT))
                            .save(output);

                    oreSmelting(
                            List.of(EmuItems.BROKEN_CARTRIDGE),
                            RecipeCategory.REDSTONE,
                            CookingBookCategory.MISC,
                            EmuItems.CARTRIDGE,
                            0.1f,
                            300,
                            "repair"
                    );
                }
            };
        }

        @Override
        public @NonNull String getName() {
            return "EmuModRecipeProvider";
        }
    }
}
