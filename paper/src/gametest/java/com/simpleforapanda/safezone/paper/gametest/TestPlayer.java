package com.simpleforapanda.safezone.paper.gametest;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.util.UUID;

/**
 * A connected player without a client, so clicks go through the server's real handling and fire real
 * events. Paper's API cannot create one, so this reaches into the server by reflection, which also
 * keeps it working on every supported version.
 */
final class TestPlayer {
	private final Object handle;
	private final Object gameMode;
	private final Object level;
	private final Object channel;

	TestPlayer(Object level, UUID id, String name) throws ReflectiveOperationException {
		this.level = level;
		Object server = call(level, "getServer");
		Object profile = Class.forName("com.mojang.authlib.GameProfile").getConstructor(UUID.class, String.class).newInstance(id, name);
		Object cookie = type("server.network.CommonListenerCookie").getMethod("createInitial", profile.getClass(), boolean.class)
			.invoke(null, profile, false);
		this.handle = construct(type("server.level.ServerPlayer"), server, level, profile, call(cookie, "clientInformation"));

		Class<?> flow = type("network.protocol.PacketFlow");
		Object connection = construct(type("network.Connection"), flow.getField("SERVERBOUND").get(null));
		Class<?> handler = Class.forName("io.netty.channel.ChannelHandler");
		Object handlers = java.lang.reflect.Array.newInstance(handler, 1);
		java.lang.reflect.Array.set(handlers, 0, connection);
		this.channel = Class.forName("io.netty.channel.embedded.EmbeddedChannel").getConstructor(handlers.getClass()).newInstance(handlers);
		connection.getClass().getField("address").set(connection, new InetSocketAddress("127.0.0.1", 1));
		call(call(server, "getPlayerList"), "placeNewPlayer", connection, this.handle, cookie);
		this.gameMode = this.handle.getClass().getField("gameMode").get(this.handle);
	}

	Player bukkit() throws ReflectiveOperationException {
		return (Player) call(this.handle, "getBukkitEntity");
	}

	/** How many chat messages the player has been sent. The connection keeps everything it is sent. */
	int chatMessages() throws ReflectiveOperationException {
		call(this.channel, "runPendingTasks");
		call(this.channel, "flush");
		int count = 0;
		for (Object packet : (Iterable<?>) call(this.channel, "outboundMessages")) {
			if (packet.getClass().getSimpleName().equals("ClientboundSystemChatPacket")) {
				count++;
			}
		}
		return count;
	}

	/** Right-clicks the middle of one face of a block. */
	void useOn(Block block, BlockFace face, EquipmentSlot slot) throws ReflectiveOperationException {
		Object hand = hand(slot);
		Object pos = construct(type("core.BlockPos"), block.getX(), block.getY(), block.getZ());
		Object hit = construct(type("world.phys.Vec3"),
			block.getX() + 0.5D + face.getModX() * 0.5D,
			block.getY() + 0.5D + face.getModY() * 0.5D,
			block.getZ() + 0.5D + face.getModZ() * 0.5D);
		Object result = construct(type("world.phys.BlockHitResult"), hit, type("core.Direction").getField(face.name()).get(null), pos, false);
		call(this.gameMode, "useItemOn", this.handle, this.level, call(this.handle, "getItemInHand", hand), hand, result);
	}

	/** Uses the held item without a block, as clients do after a click on a block did nothing. */
	void useItem() throws ReflectiveOperationException {
		Object hand = hand(EquipmentSlot.HAND);
		call(this.gameMode, "useItem", this.handle, this.level, call(this.handle, "getItemInHand", hand), hand);
	}

	static Object call(Object target, String name, Object... arguments) throws ReflectiveOperationException {
		for (Method method : target.getClass().getMethods()) {
			if (method.getName().equals(name) && !method.isBridge() && accepts(method.getParameterTypes(), arguments)) {
				method.setAccessible(true);
				return method.invoke(target, arguments);
			}
		}
		throw new NoSuchMethodException(target.getClass() + "." + name);
	}

	private static Object hand(EquipmentSlot slot) throws ReflectiveOperationException {
		return type("world.InteractionHand").getField(slot == EquipmentSlot.HAND ? "MAIN_HAND" : "OFF_HAND").get(null);
	}

	private static Class<?> type(String name) throws ClassNotFoundException {
		return Class.forName("net.minecraft." + name);
	}

	private static Object construct(Class<?> type, Object... arguments) throws ReflectiveOperationException {
		for (Constructor<?> constructor : type.getConstructors()) {
			if (accepts(constructor.getParameterTypes(), arguments)) {
				return constructor.newInstance(arguments);
			}
		}
		throw new NoSuchMethodException(type + " constructor");
	}

	private static boolean accepts(Class<?>[] parameters, Object[] arguments) {
		if (parameters.length != arguments.length) {
			return false;
		}
		for (int i = 0; i < parameters.length; i++) {
			Class<?> boxed = java.lang.invoke.MethodType.methodType(parameters[i]).wrap().returnType();
			if (!boxed.isInstance(arguments[i])) {
				return false;
			}
		}
		return true;
	}
}
