package com.ultikits.plugins.worlds.listener;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.mockito.Mockito.*;

class ProtectionTest {
    private final WorldListener listener = new WorldListener();
    private WorldSettings settings;
    private Player player;
    private World world;
    private Block block;

    @BeforeEach
    void setup() throws Exception {
        UltiWorldsTestHelper.setUp();
        player = UltiWorldsTestHelper.createMockPlayer("Tester", UUID.randomUUID());
        when(player.hasPermission("ultiworlds.bypass.protection")).thenReturn(false);
        world = mock(World.class);
        when(world.getName()).thenReturn("target");
        block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        settings = WorldSettings.builder().build();
        WorldService service = mock(WorldService.class);
        when(service.getOrCreateSettings("target")).thenReturn(settings);
        UltiWorldsTestHelper.setField(listener, "worldService", service);
        UltiWorldsTestHelper.setField(listener, "messages", UltiWorldsTestHelper.messages());
    }

    @AfterEach
    void cleanup() throws Exception {
        UltiWorldsTestHelper.tearDown();
    }

    private <T extends Entity> T target(Class<T> type) {
        T entity = mock(type);
        when(entity.getWorld()).thenReturn(world);
        return entity;
    }

    private void fire(Event event) throws Exception {
        for (var method : WorldListener.class.getMethods()) {
            if (method.isAnnotationPresent(EventHandler.class) && method.getParameterTypes()[0].isInstance(event)) {
                method.invoke(listener, event);
            }
        }
    }

    private <T extends Event & Cancellable> void check(T event) throws Exception {
        when(player.hasPermission("ultiworlds.bypass.protection")).thenReturn(true);
        fire(event);
        verify(event, never()).setCancelled(true);
        when(player.hasPermission("ultiworlds.bypass.protection")).thenReturn(false);
        fire(event);
        verify(event).setCancelled(true);
        verify(player).sendMessage(any(Component.class));
    }

    @Test
    void playerBucketFill() throws Exception {
        settings.setProtectBreak(true);
        var event = mock(PlayerBucketFillEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getBlock()).thenReturn(block);
        check(event);
    }

    @Test
    void playerBucketEmpty() throws Exception {
        settings.setProtectPlace(true);
        var event = mock(PlayerBucketEmptyEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getBlock()).thenReturn(block);
        check(event);
    }

    @Test
    void playerBucketEntity() throws Exception {
        settings.setProtectBreak(true);
        var event = mock(PlayerBucketEntityEvent.class);
        when(event.getPlayer()).thenReturn(player);
        var entity = target(Cod.class);
        when(event.getEntity()).thenReturn(entity);
        check(event);
    }

    @ParameterizedTest
    @ValueSource(classes = {Boat.class, Minecart.class, EnderCrystal.class, ArmorStand.class})
    void entityPlace(Class<? extends Entity> type) throws Exception {
        settings.setProtectPlace(true);
        var event = mock(EntityPlaceEvent.class);
        when(event.getPlayer()).thenReturn(player);
        var entity = target(type);
        when(event.getEntity()).thenReturn(entity);
        check(event);
    }

    @ParameterizedTest
    @ValueSource(classes = {Painting.class, ItemFrame.class})
    void hangingPlace(Class<? extends Hanging> type) throws Exception {
        settings.setProtectPlace(true);
        var event = mock(HangingPlaceEvent.class);
        when(event.getPlayer()).thenReturn(player);
        var entity = target(type);
        when(event.getEntity()).thenReturn(entity);
        check(event);
    }

    @ParameterizedTest
    @ValueSource(classes = {Painting.class, ItemFrame.class})
    void hangingBreakByEntity(Class<? extends Hanging> type) throws Exception {
        settings.setProtectBreak(true);
        var event = mock(HangingBreakByEntityEvent.class);
        when(event.getRemover()).thenReturn(player);
        var entity = target(type);
        when(event.getEntity()).thenReturn(entity);
        check(event);
    }

    @ParameterizedTest
    @ValueSource(classes = {Boat.class, Minecart.class})
    void vehicleDamage(Class<? extends Vehicle> type) throws Exception {
        settings.setProtectBreak(true);
        var event = mock(VehicleDamageEvent.class);
        when(event.getAttacker()).thenReturn(player);
        var entity = target(type);
        when(event.getVehicle()).thenReturn(entity);
        check(event);
    }

    @Test
    void playerArmorStandManipulate() throws Exception {
        settings.setProtectInteract(true);
        var event = mock(PlayerArmorStandManipulateEvent.class);
        when(event.getPlayer()).thenReturn(player);
        var entity = target(ArmorStand.class);
        when(event.getRightClicked()).thenReturn(entity);
        check(event);
    }

    @Test
    void frameInteraction() throws Exception {
        var event = mock(PlayerInteractEntityEvent.class);
        var frame = target(ItemFrame.class);
        when(event.getRightClicked()).thenReturn(frame);
        when(event.getPlayer()).thenReturn(player);
        settings.setProtectBreak(true);
        fire(event);
        verify(event, never()).setCancelled(true);
        settings.setProtectBreak(false);
        settings.setProtectInteract(true);
        check(event);
    }

    @Test
    void milkAndTradingRemainAvailable() throws Exception {
        settings.setProtectBreak(true);
        settings.setProtectInteract(true);
        var milk = mock(PlayerBucketFillEvent.class);
        var item = mock(org.bukkit.inventory.ItemStack.class);
        when(item.getType()).thenReturn(org.bukkit.Material.MILK_BUCKET);
        when(milk.getItemStack()).thenReturn(item);
        when(milk.getPlayer()).thenReturn(player);
        when(milk.getBlock()).thenReturn(block);
        fire(milk);
        verify(milk, never()).setCancelled(true);
        var event = mock(PlayerInteractEntityEvent.class);
        var villager = target(Villager.class);
        when(event.getRightClicked()).thenReturn(villager);
        when(event.getPlayer()).thenReturn(player);
        fire(event);
        verify(event, never()).setCancelled(true);
    }

    @ParameterizedTest
    @ValueSource(classes = {Cow.class, Villager.class, Bat.class, Wolf.class, Cod.class,
            ArmorStand.class, ItemFrame.class})
    void projectile(Class<? extends Entity> type) throws Exception {
        settings.setProtectBreak(true);
        var event = mock(EntityDamageByEntityEvent.class);
        var entity = target(type);
        var arrow = mock(Arrow.class);
        when(event.getEntity()).thenReturn(entity);
        when(event.getDamager()).thenReturn(arrow);
        checkArrow(event, arrow);
    }

    @ParameterizedTest
    @ValueSource(classes = {Painting.class, ItemFrame.class})
    void arrowHitsHanging(Class<? extends Hanging> type) throws Exception {
        settings.setProtectBreak(true);
        var event = mock(HangingBreakByEntityEvent.class);
        var hanging = target(type);
        var arrow = mock(Arrow.class);
        when(event.getEntity()).thenReturn(hanging);
        when(event.getRemover()).thenReturn(arrow);
        checkArrow(event, arrow);
    }

    @ParameterizedTest
    @ValueSource(classes = {Boat.class, Minecart.class})
    void arrowHitsVehicle(Class<? extends Vehicle> type) throws Exception {
        settings.setProtectBreak(true);
        var event = mock(VehicleDamageEvent.class);
        var vehicle = target(type);
        var arrow = mock(Arrow.class);
        when(event.getVehicle()).thenReturn(vehicle);
        when(event.getAttacker()).thenReturn(arrow);
        checkArrow(event, arrow);
    }

    private <T extends Event & Cancellable> void checkArrow(T event, Arrow arrow) throws Exception {
        fire(event);
        verify(event, never()).setCancelled(true);
        when(arrow.getShooter()).thenReturn(player);
        check(event);
        when(player.getTicksLived()).thenReturn(20);
        fire(event);
        verify(event, times(2)).setCancelled(true);
        verify(player).sendMessage(any(Component.class));
    }

    @Test
    void lingeringDamageIsBlockedOnEveryPulseButReportedOncePerCloud() throws Exception {
        settings.setProtectBreak(true);
        var event = mock(EntityDamageByEntityEvent.class);
        var cow = target(Cow.class);
        var cloud = mock(AreaEffectCloud.class);
        when(event.getEntity()).thenReturn(cow);
        when(event.getDamager()).thenReturn(cloud);
        fire(event);
        verify(event, never()).setCancelled(true);
        when(cloud.getSource()).thenReturn(player);
        check(event);
        when(player.getTicksLived()).thenReturn(20);
        fire(event);
        verify(event, times(2)).setCancelled(true);
        verify(player).sendMessage(any(Component.class));

        var otherCloud = mock(AreaEffectCloud.class);
        when(otherCloud.getSource()).thenReturn(player);
        when(event.getDamager()).thenReturn(otherCloud);
        when(player.getTicksLived()).thenReturn(40);
        fire(event);
        verify(event, times(3)).setCancelled(true);
        verify(player, times(2)).sendMessage(any(Component.class));
    }

    @Test
    void melee() throws Exception {
        var event = mock(EntityDamageByEntityEvent.class);
        when(event.getDamager()).thenReturn(player);
        var cow = target(Cow.class);
        when(event.getEntity()).thenReturn(cow);
        fire(event);
        settings.setProtectBreak(true);
        var zombie = target(Zombie.class);
        when(event.getEntity()).thenReturn(zombie);
        fire(event);
        verify(event, never()).setCancelled(true);
        when(event.getEntity()).thenReturn(cow);
        check(event);
    }

    @Test
    void overlappingEvents() throws Exception {
        settings.setProtectInteract(true);
        settings.setProtectPlace(true);
        var interact = mock(PlayerInteractEvent.class);
        when(interact.getPlayer()).thenReturn(player);
        when(interact.getClickedBlock()).thenReturn(block);
        fire(interact);
        var event = mock(PlayerBucketEmptyEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getBlock()).thenReturn(block);
        fire(event);
        verify(event).setCancelled(true);
        verify(player).sendMessage(any(Component.class));
    }

    private PlayerInteractEvent click(Action action, Material item, EquipmentSlot hand) {
        var click = mock(PlayerInteractEvent.class);
        when(click.getClickedBlock()).thenReturn(block);
        when(click.getPlayer()).thenReturn(player);
        when(click.getAction()).thenReturn(action);
        when(click.getHand()).thenReturn(hand);
        when(click.getMaterial()).thenReturn(item);
        return click;
    }

    @ParameterizedTest
    @ValueSource(strings = {"STONE", "DRAGON_EGG", "NOTE_BLOCK", "REDSTONE_ORE", "DEEPSLATE_REDSTONE_ORE"})
    void miningSurvivesInteractionProtection(String name) throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.valueOf(name));
        var click = click(Action.LEFT_CLICK_BLOCK, Material.IRON_PICKAXE, EquipmentSlot.HAND);
        fire(click);
        verify(click, never()).setCancelled(true);
        verify(click, never()).setUseInteractedBlock(any());
        verify(player, never()).sendMessage(any(Component.class));
        if (name.equals("STONE")) return;
        BlockEvent effect = switch (name) {
            case "DRAGON_EGG" -> mock(BlockFromToEvent.class);
            case "NOTE_BLOCK" -> mock(NotePlayEvent.class);
            default -> null;
        };
        if (effect != null) {
            if (effect instanceof NotePlayEvent) MockBukkit.getMock().getScheduler().performOneTick();
            when(effect.getBlock()).thenReturn(block);
            fire(effect);
            verify((Cancellable) effect).setCancelled(true);
        } else {
            var light = mock(EntityChangeBlockEvent.class);
            when(light.getBlock()).thenReturn(block);
            when(light.getEntity()).thenReturn(player);
            fire(light);
            verify(light).setCancelled(true);
            verify(player, never()).sendMessage(any(Component.class));
            return;
        }
        verify(player).sendMessage(any(Component.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"STONE", "BUCKET", "WATER_BUCKET", "LAVA_BUCKET", "COD_BUCKET",
        "PAINTING", "ITEM_FRAME", "GLOW_ITEM_FRAME", "ARMOR_STAND", "OAK_BOAT", "BAMBOO_CHEST_RAFT",
        "MINECART", "HOPPER_MINECART", "END_CRYSTAL"})
    void secondaryUseSkipsChestButKeepsNativePlacement(String name) throws Exception {
        when(player.getCurrentInput()).thenReturn(mock(org.bukkit.Input.class));
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.CHEST);
        for (var hand : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND}) {
            var event = click(Action.RIGHT_CLICK_BLOCK, Material.valueOf(name), hand);
            fire(event);
            verify(event, never()).setCancelled(true);
            verify(event, never()).setUseInteractedBlock(Event.Result.DENY);
            verify(player).setSneaking(true);
            MockBukkit.getMock().getScheduler().performOneTick();
            verify(player).setSneaking(false);
            verify(player, never()).sendMessage(any(Component.class));
            clearInvocations(player);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"IRON_HOE", "IRON_SHOVEL", "IRON_AXE", "BONE_MEAL", "FLINT_AND_STEEL", "COW_SPAWN_EGG"})
    void otherItemsStillDenied(String name) throws Exception {
        settings.setProtectInteract(true);
        check(click(Action.RIGHT_CLICK_BLOCK, Material.valueOf(name), EquipmentSlot.OFF_HAND));
    }

    @Test
    void tramplingStillDenied() throws Exception {
        settings.setProtectInteract(true);
        check(click(Action.PHYSICAL, Material.AIR, null));
    }

    @Test
    void deniedItemCannotOpenChest() throws Exception {
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.CHEST);
        var event = click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND);
        when(event.useItemInHand()).thenReturn(Event.Result.DENY);
        fire(event);
        verify(event).setUseInteractedBlock(Event.Result.DENY);
        verify(player, never()).setSneaking(anyBoolean());
    }

    @Test
    void spectatorCannotUsePlacementToOpenChest() throws Exception {
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.CHEST);
        when(player.getGameMode()).thenReturn(org.bukkit.GameMode.SPECTATOR);
        check(click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND));
    }

    @Test
    void emptyHandOnStoneDoesNotPreemptOffhandNotice() throws Exception {
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.STONE);
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.AIR, EquipmentSlot.HAND));
        verify(player, never()).sendMessage(any(Component.class));
    }

    @Test
    void attackExpiresBeforeLaterRedstonePlayback() throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.NOTE_BLOCK);
        fire(click(Action.LEFT_CLICK_BLOCK, Material.AIR, EquipmentSlot.HAND));
        MockBukkit.getMock().getScheduler().performTicks(3);
        var note = mock(NotePlayEvent.class);
        when(note.getBlock()).thenReturn(block);
        fire(note);
        verify(note, never()).setCancelled(true);
    }

    @Test
    void existingSneakAndBypassAreUntouched() throws Exception {
        when(block.getType()).thenReturn(Material.CHEST);
        settings.setProtectInteract(true);
        when(player.isSneaking()).thenReturn(true);
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND));
        when(player.isSneaking()).thenReturn(false);
        when(player.hasPermission("ultiworlds.bypass.protection")).thenReturn(true);
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND));
        verify(player, never()).setSneaking(anyBoolean());
    }

    @Test
    void everyBlockItemCanReachPlacement() throws Exception {
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.STONE);
        var missed = new java.util.ArrayList<Material>();
        for (Material item : Material.values()) {
            if (item.isLegacy() || item.isAir() || !item.isItem() || !item.asItemType().hasBlockType()) continue;
            var event = click(Action.RIGHT_CLICK_BLOCK, item, EquipmentSlot.HAND);
            doAnswer(call -> { missed.add(item); return null; }).when(event).setCancelled(true);
            fire(event);
        }
        org.assertj.core.api.Assertions.assertThat(missed).isEmpty();
        verify(player, never()).sendMessage(any(Component.class));
        verify(player, never()).setSneaking(anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"REDSTONE", "STRING", "POWDER_SNOW_BUCKET", "WHEAT_SEEDS", "COCOA_BEANS",
        "CARROT", "POTATO", "TORCHFLOWER_SEEDS", "PITCHER_POD", "BEETROOT_SEEDS", "SWEET_BERRIES",
        "GLOW_BERRIES", "PUMPKIN_SEEDS", "MELON_SEEDS", "NETHER_WART"})
    void plantingAndEatingDoNotTriggerInteractionWarnings(String name) throws Exception {
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.STONE);
        var event = click(Action.RIGHT_CLICK_BLOCK, Material.valueOf(name), EquipmentSlot.OFF_HAND);
        fire(event);
        verify(event, never()).setCancelled(true);
        verify(player, never()).sendMessage(any(Component.class));
        verify(player, never()).setSneaking(anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"STONE", "OAK_STAIRS", "COBBLESTONE_STAIRS"})
    void ordinaryPlacementNeverChangesSneaking(String name) throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.valueOf(name));
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND));
        verify(player, never()).setSneaking(anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHEST", "OAK_FENCE", "CAKE", "FLOWER_POT", "JUKEBOX", "CAULDRON",
        "WATER_CAULDRON", "OAK_SIGN", "OAK_WALL_SIGN", "LEVER", "OAK_DOOR"})
    void interactivePlacementRestoresBeforeTheNextTick(String name) throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        settings.setProtectPlace(true);
        when(player.getCurrentInput()).thenReturn(mock(org.bukkit.Input.class));
        when(block.getType()).thenReturn(Material.valueOf(name));
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.CARROT, EquipmentSlot.HAND));
        verify(player).setSneaking(true);
        var placed = mock(BlockPlaceEvent.class);
        when(placed.getPlayer()).thenReturn(player);
        when(placed.getBlock()).thenReturn(block);
        fire(placed);
        verify(placed).setCancelled(true);
        verify(player).setSneaking(false);
        MockBukkit.getMock().getScheduler().performOneTick();
        verify(player).setSneaking(false);
    }

    @Test
    void manualSneakWinsDuringFallback() throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        var input = mock(org.bukkit.Input.class);
        when(player.getCurrentInput()).thenReturn(input);
        when(block.getType()).thenReturn(Material.CHEST);
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND));
        when(input.isSneak()).thenReturn(true);
        MockBukkit.getMock().getScheduler().performOneTick();
        verify(player, never()).setSneaking(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"quit", "death", "world"})
    void transitionEndsPendingSecondaryUse(String transition) throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.CHEST);
        when(player.getCurrentInput()).thenReturn(mock(org.bukkit.Input.class));
        when(player.getWorld()).thenReturn(world);
        fire(click(Action.RIGHT_CLICK_BLOCK, Material.STONE, EquipmentSlot.HAND));
        verify(player).setSneaking(true);
        switch (transition) {
            case "quit" -> {
                var quit = mock(PlayerQuitEvent.class);
                when(quit.getPlayer()).thenReturn(player);
                fire(quit);
            }
            case "death" -> {
                var death = mock(org.bukkit.event.entity.PlayerDeathEvent.class);
                when(death.getEntity()).thenReturn(player);
                fire(death);
            }
            case "world" -> {
                when(world.getPersistentDataContainer()).thenReturn(mock(org.bukkit.persistence.PersistentDataContainer.class));
                var change = mock(PlayerChangedWorldEvent.class);
                when(change.getPlayer()).thenReturn(player);
                when(change.getFrom()).thenReturn(world);
                fire(change);
            }
        }
        verify(player).setSneaking(false);
        clearInvocations(player);
        MockBukkit.getMock().getScheduler().performOneTick();
        verifyNoInteractions(player);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "WOODEN_PICKAXE,TORCH,STONE,false", "WOODEN_PICKAXE,TORCH,STONE,true",
        "AIR,OAK_PLANKS,CHEST,false", "AIR,OAK_PLANKS,CHEST,true",
        "WOODEN_PICKAXE,WATER_BUCKET,STONE,false", "WOODEN_PICKAXE,WATER_BUCKET,STONE,true"})
    void offhandDeterminesNotice(Material main, Material off, Material target, boolean denied) throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        settings.setProtectPlace(denied);
        settings.setProtectBreak(true);
        when(block.getType()).thenReturn(target);
        when(player.isSneaking()).thenReturn(target == Material.CHEST);
        var stack = new org.bukkit.inventory.ItemStack(off);
        when(player.getInventory().getItemInOffHand()).thenReturn(stack);
        fire(click(Action.RIGHT_CLICK_BLOCK, main, EquipmentSlot.HAND));
        var second = click(Action.RIGHT_CLICK_BLOCK, off, EquipmentSlot.OFF_HAND);
        fire(second);
        verify(second, never()).setCancelled(true);
        verify(player, never()).sendMessage(any(Component.class));
        if (off == Material.WATER_BUCKET) {
            var empty = mock(PlayerBucketEmptyEvent.class);
            when(empty.getPlayer()).thenReturn(player);
            when(empty.getBlock()).thenReturn(block);
            fire(empty);
            verify(empty, times(denied ? 1 : 0)).setCancelled(true);
        } else {
            var place = mock(BlockPlaceEvent.class);
            when(place.getPlayer()).thenReturn(player);
            when(place.getBlock()).thenReturn(block);
            fire(place);
            verify(place, times(denied ? 1 : 0)).setCancelled(true);
        }
        MockBukkit.getMock().getScheduler().performTicks(3);
        verify(player, times(denied ? 1 : 0)).sendMessage(any(Component.class));
        if (denied) verify(player).sendMessage((Component) argThat((Component c) ->
            net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(c).contains("cannot place")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"IRON_HOE", "BONE_MEAL", "AIR"})
    void mainHandStillBlockedWithOffhandBlock(String name) throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(name.equals("AIR") ? Material.CHEST : Material.GRASS_BLOCK);
        var stack = new org.bukkit.inventory.ItemStack(Material.TORCH);
        when(player.getInventory().getItemInOffHand()).thenReturn(stack);
        var main = click(Action.RIGHT_CLICK_BLOCK, Material.valueOf(name), EquipmentSlot.HAND);
        fire(main);
        verify(main).setCancelled(true);
        MockBukkit.getMock().getScheduler().performTicks(3);
        verify(player).sendMessage(any(Component.class));
    }

    @Test
    void queuedNoteConsumesOnlyOneAttack() throws Exception {
        MockBukkit.createMockPlugin("UltiTools");
        settings.setProtectInteract(true);
        when(block.getType()).thenReturn(Material.NOTE_BLOCK);
        fire(click(Action.LEFT_CLICK_BLOCK, Material.AIR, EquipmentSlot.HAND));
        var note = mock(NotePlayEvent.class);
        when(note.getBlock()).thenReturn(block);
        MockBukkit.getMock().getScheduler().performOneTick();
        fire(note);
        verify(note).setCancelled(true);
        MockBukkit.getMock().getScheduler().performTicks(3);
        fire(note);
        verify(note, times(1)).setCancelled(true);
    }
}
