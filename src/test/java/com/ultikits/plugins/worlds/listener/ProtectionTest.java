package com.ultikits.plugins.worlds.listener;

import com.ultikits.plugins.worlds.UltiWorldsTestHelper;
import com.ultikits.plugins.worlds.entity.WorldSettings;
import com.ultikits.plugins.worlds.service.WorldService;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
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
}
