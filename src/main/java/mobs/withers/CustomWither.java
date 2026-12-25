package mobs.withers;

import mobs.CustomMob;
import org.bukkit.entity.WitherSkull;

public interface CustomWither extends CustomMob {
	void whenShootingSkull(WitherSkull skull);
}
