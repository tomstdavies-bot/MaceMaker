package dev.macemaker;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

public class MaceMaker implements ClientModInitializer {
    private static final Map<String, Predicate<ItemStack>> TARGETS = new LinkedHashMap<>();
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("macemaker.txt");
    private String target = "mace";
    private int cooldown;

    private static void add(String name, Item item) {
        TARGETS.put(name, stack -> stack.is(item));
    }

    static {
        add("mace", Items.HEAVY_CORE); // vaults never give a finished mace
        add("egap", Items.ENCHANTED_GOLDEN_APPLE);
        TARGETS.put("windburst", stack -> stack
                .getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)
                .keySet().stream().anyMatch(e -> e.is(Enchantments.WIND_BURST)));
        add("flowtrim", Items.FLOW_ARMOR_TRIM_SMITHING_TEMPLATE);
        add("flowpattern", Items.FLOW_BANNER_PATTERN);
        add("disc", Items.MUSIC_DISC_CREATOR);
        add("diamondblock", Items.DIAMOND_BLOCK);
        add("emeraldblock", Items.EMERALD_BLOCK);
        add("diamondaxe", Items.DIAMOND_AXE);
        add("diamondchestplate", Items.DIAMOND_CHESTPLATE);
        add("off", Items.AIR);
    }

    @Override
    public void onInitializeClient() {
        load();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            for (String root : new String[]{"MaceMaker", "macemaker"}) {
                var command = ClientCommandManager.literal(root);
                for (String word : new String[]{"Change", "change"}) {
                    command.then(ClientCommandManager.literal(word)
                        .then(ClientCommandManager.argument("item", StringArgumentType.word())
                            .suggests((ctx, builder) -> {
                                String typed = builder.getRemaining().toLowerCase();
                                TARGETS.keySet().stream().filter(k -> k.startsWith(typed)).forEach(builder::suggest);
                                return builder.buildFuture();
                            })
                            .executes(ctx -> {
                                String name = StringArgumentType.getString(ctx, "item").toLowerCase();
                                if (!TARGETS.containsKey(name)) {
                                    ctx.getSource().sendError(Component.literal("Choose one of: " + String.join(", ", TARGETS.keySet())));
                                    return 0;
                                }
                                target = name;
                                save();
                                ctx.getSource().sendFeedback(Component.literal("MaceMaker target: " + name));
                                return 1;
                            })));
                }
                dispatcher.register(command);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        if (cooldown > 0) { cooldown--; return; }
        if (target.equals("off") || mc.player == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (!mc.player.getMainHandItem().is(Items.OMINOUS_TRIAL_KEY)) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

        BlockPos pos = hit.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        if (!state.is(Blocks.VAULT) || !state.getValue(VaultBlock.OMINOUS)
                || state.getValue(VaultBlock.STATE) != VaultState.ACTIVE) return;
        if (!(mc.level.getBlockEntity(pos) instanceof VaultBlockEntity vault)) return;
        if (!TARGETS.get(target).test(vault.getSharedData().getDisplayItem())) return;

        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        mc.player.swing(InteractionHand.MAIN_HAND);
        mc.player.displayClientMessage(Component.literal("MaceMaker: opened on " + target), true);
        cooldown = 40;
    }

    private void load() {
        try {
            if (Files.exists(CONFIG)) {
                String saved = Files.readString(CONFIG).trim();
                if (TARGETS.containsKey(saved)) target = saved;
            }
        } catch (IOException ignored) { }
    }

    private void save() {
        try {
            Files.writeString(CONFIG, target);
        } catch (IOException ignored) { }
    }
}
