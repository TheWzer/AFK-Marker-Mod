package com.wizyaka.testtovmod;

import com.wizyaka.testtovmod.commands.StatusCommand;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod("testtovmod")
public class Testtovmod {
	private static final Logger LOGGER = LogManager.getLogger();

	private MinecraftServer server;
	private int tickCounter = 0;
	public static final Map<UUID, PlayerData> playerData = new ConcurrentHashMap<>();
	private static final long AFK_TIMEOUT = 60000L;

	public Testtovmod() {
		IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
		modEventBus.addListener(this::commonSetup);
		MinecraftForge.EVENT_BUS.register(this);
		MinecraftForge.EVENT_BUS.addListener(this::commandRegistry);
	}

	private void commonSetup(final FMLCommonSetupEvent event) {
		LOGGER.info("AFK Marker Mod загружен!");
	}

	@SubscribeEvent
	public void onServerStarting(ServerStartingEvent event) {
		this.server = event.getServer();
		LOGGER.info("Сервер сохранён для AFK-маркера");
	}
	public void commandRegistry(RegisterCommandsEvent event) {
		StatusCommand.register(event.getDispatcher());

	}
	@SubscribeEvent
	public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity().level.isClientSide()) return;
		ServerPlayer player = (ServerPlayer) event.getEntity();
		UUID uuid = player.getUUID();
		PlayerData data = playerData.get(uuid);
		if (data != null) {
			data.cleanup(player);
		}
		playerData.remove(uuid);
	}

	@SubscribeEvent
	public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity().level.isClientSide()) return;
		ServerPlayer player = (ServerPlayer) event.getEntity();
		UUID uuid = player.getUUID();
		PlayerData data = playerData.remove(uuid);
		if (data != null) {
			data.cleanup(player);
		}
	}

	@SubscribeEvent
	public void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || server == null) return;

		tickCounter++;
		long now = System.currentTimeMillis();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID uuid = player.getUUID();
			PlayerData data = playerData.computeIfAbsent(uuid, k -> {
				PlayerData d = new PlayerData();
				d.update(player);
				return d;
			});

			// Проверка активности
			boolean active = Math.abs(player.getX() - data.x) > 0.001 ||
					Math.abs(player.getY() - data.y) > 0.001 ||
					Math.abs(player.getZ() - data.z) > 0.001 ||
					Math.abs(player.getYRot() - data.yaw) > 0.1f ||
					Math.abs(player.getXRot() - data.pitch) > 0.1f;

			if (active) {
				// Активен: сбрасываем AFK
				if (data.isAFK) {
					data.cleanup(player);
					LOGGER.info("Игрок {} вернулся из AFK", player.getName().getString());
				}
				data.lastActive = now;
				data.update(player);
			} else {
				// Неактивен: проверяем таймаут
				if (now - data.lastActive > AFK_TIMEOUT) {
					if (!data.isAFK) {
						// Включаем AFK-маркер
						data.isAFK = true;
						player.addEffect(new MobEffectInstance(MobEffects.GLOWING, Integer.MAX_VALUE / 2, 0, false, true));
						Vec3 standPos = player.position().add(0, 0, 0);
						ArmorStand stand = EntityType.ARMOR_STAND.create(player.level);
						if (stand != null) {
							stand.moveTo(standPos.x, standPos.y, standPos.z, player.getYRot(), player.getXRot());
							stand.setInvisible(true);
							stand.setNoGravity(true);
							stand.setCustomName(new TextComponent("§c[AFK]"));
							stand.setCustomNameVisible(true);
							player.level.addFreshEntity(stand);
							data.afkStand = stand;
						}
						LOGGER.info("Игрок {} отмечен как AFK", player.getName().getString());
					} else {
						// Обновляем позицию таблички
						if (data.afkStand != null) {
							data.afkStand.setPos(player.position().add(0, 0.2, 0));
						}
					}
				}
			}

			// Частицы для AFK (каждые 10 тиков ~0.5 сек)
			if (data.isAFK && tickCounter % 10 == 0) {
				ServerLevel level = (ServerLevel) player.level;
				for (int i = 0; i < 3; i++) {
					double px = player.getX() + (level.random.nextDouble() - 0.5) * 0.5;
					double py = player.getY() + 1.0 + level.random.nextDouble() * 0.5;
					double pz = player.getZ() + (level.random.nextDouble() - 0.5) * 0.5;
					level.addParticle(ParticleTypes.ENCHANT, px, py, pz, 0.0, 0.0, 0.0);
				}
			}
		}
	}

	public static class PlayerData {
		long lastActive = System.currentTimeMillis();
		double x = 0, y = 0, z = 0;
		float yaw = 0, pitch = 0;
		public boolean isAFK = false;
		ArmorStand afkStand = null;

		public void update(ServerPlayer player) {
			x = player.getX();
			y = player.getY();
			z = player.getZ();
			yaw = player.getYRot();
			pitch = player.getXRot();
		}

		public void cleanup(ServerPlayer player) {
			if (afkStand != null) {
				afkStand.discard();
				afkStand = null;
			}
			player.removeEffect(MobEffects.GLOWING);
			isAFK = false;
		}
	}
}