package com.evolutionmod.network;

import com.evolutionmod.core.EvolutionCapability;
import com.evolutionmod.genetics.Genome;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Paquet de synchronisation du génome d'une entité vers le client.
 * Envoyé lors du spawn et après chaque évolution.
 */
public class SyncGenomePacket {

    private final int entityId;
    private final CompoundTag genomeNbt;

    public SyncGenomePacket(int entityId, Genome genome) {
        this.entityId = entityId;
        this.genomeNbt = genome.toNBT();
    }

    public SyncGenomePacket(int entityId, CompoundTag nbt) {
        this.entityId = entityId;
        this.genomeNbt = nbt;
    }

    public static void encode(SyncGenomePacket packet, FriendlyByteBuf buf) {
        buf.writeInt(packet.entityId);
        buf.writeNbt(packet.genomeNbt);
    }

    public static SyncGenomePacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readInt();
        CompoundTag nbt = buf.readNbt();
        return new SyncGenomePacket(entityId, nbt);
    }

    public static void handle(SyncGenomePacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            // Côté client : mettre à jour le génome de l'entité
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) {
                Entity entity = mc.level.getEntity(packet.entityId);
                if (entity instanceof LivingEntity livingEntity) {
                    EvolutionCapability.getEvolutionData(livingEntity).ifPresent(evoData -> {
                        evoData.setGenome(Genome.fromNBT(packet.genomeNbt));
                    });
                }
            }
        });
        context.setPacketHandled(true);
    }
}
