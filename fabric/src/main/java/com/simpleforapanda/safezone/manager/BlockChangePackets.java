package com.simpleforapanda.safezone.manager;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds client-side block changes, grouped by chunk section so nearby ones share a packet. */
public final class BlockChangePackets {
	private BlockChangePackets() {
	}

	public static List<Packet<?>> group(Map<BlockPos, BlockState> changes) {
		Map<SectionPos, List<Map.Entry<BlockPos, BlockState>>> sections = new HashMap<>();
		for (Map.Entry<BlockPos, BlockState> change : changes.entrySet()) {
			sections.computeIfAbsent(SectionPos.of(change.getKey()), ignored -> new ArrayList<>()).add(change);
		}

		List<Packet<?>> packets = new ArrayList<>(sections.size());
		sections.forEach((section, sectionChanges) -> packets.add(sectionChanges.size() == 1
			? new ClientboundBlockUpdatePacket(sectionChanges.getFirst().getKey(), sectionChanges.getFirst().getValue())
			: sectionPacket(section, sectionChanges)));
		return packets;
	}

	/**
	 * The packet's public constructor only reads real blocks from a chunk, so this goes through
	 * its network format to send blocks that exist on the client only.
	 */
	private static Packet<?> sectionPacket(SectionPos section, List<Map.Entry<BlockPos, BlockState>> changes) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeLong(section.asLong());
			buffer.writeVarInt(changes.size());
			for (Map.Entry<BlockPos, BlockState> change : changes) {
				buffer.writeVarLong((long) Block.getId(change.getValue()) << 12 | SectionPos.sectionRelativePos(change.getKey()));
			}
			return ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.decode(buffer);
		} finally {
			buffer.release();
		}
	}
}
