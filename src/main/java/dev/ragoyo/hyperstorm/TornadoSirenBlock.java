package dev.ragoyo.hyperstorm;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

/** Placeable warning siren. The server checks the live storm simulation. */
public final class TornadoSirenBlock extends Block {
    public TornadoSirenBlock(Settings settings) { super(settings); }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state,
                         net.minecraft.entity.LivingEntity placer,
                         net.minecraft.item.ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        if (!world.isClient) world.scheduleBlockTick(pos, this, 10);
    }

    @Override
    public void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        float signal = StormController.warningSignal(world, pos);
        if (signal > 0.0f) {
            world.playSound(null, pos, HyperStorm.TORNADO_SIREN_SOUND,
                SoundCategory.WEATHER, 3.0f, 1.0f);
            world.scheduleBlockTick(pos, this, 160);
        } else {
            world.scheduleBlockTick(pos, this, 20);
        }
    }
}
