package com.wizyaka.testtovmod.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wizyaka.testtovmod.Testtovmod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.TextComponent;

import java.util.UUID;

public class StatusCommand {
	public static void register(CommandDispatcher dispatcher) {
		dispatcher.register(
				Commands.literal("afkstatus")
						.executes(ctx -> {
							UUID uuid = ctx.getSource().getPlayerOrException().getUUID();
							Testtovmod.PlayerData data = Testtovmod.playerData.computeIfAbsent(uuid, k -> {
								Testtovmod.PlayerData d = new Testtovmod.PlayerData();
								try {
									d.update(ctx.getSource().getPlayerOrException());
								} catch (CommandSyntaxException e) {
									throw new RuntimeException(e);
								}
								return d;
							});
							if (data.isAFK) {
								ctx.getSource().sendSuccess(new TextComponent("Вы AFK"), false);
								return 1;
							} else {
								ctx.getSource().sendSuccess(new TextComponent("Вы Активны"), false);
								return 0;
							}
						})
		);

	}
}
