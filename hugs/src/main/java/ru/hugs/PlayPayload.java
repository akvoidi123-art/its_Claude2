package ru.hugs;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/** Sent by the server plugin: someone starts an animation with someone. Layout: byte action, uuid actor, uuid target, short ticks. */
public record PlayPayload(int action, UUID actor, UUID target, int ticks) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PlayPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("hugs", "play"));

    public static final StreamCodec<FriendlyByteBuf, PlayPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeByte(p.action);
                buf.writeUUID(p.actor);
                buf.writeUUID(p.target);
                buf.writeShort(p.ticks);
            },
            buf -> new PlayPayload(buf.readByte(), buf.readUUID(), buf.readUUID(), buf.readShort()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
