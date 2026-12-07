package smile_libbox.client.compat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * 几个零散但会变签名的 MC 调用，统一收在库里按版本编译。
 *
 * <p>使用方只看到这几个固定静态方法，单 jar 里不需要出现任何
 * {@code KeyMapping.Category} / {@code Window#handle} 之类的版本相关符号。</p>
 */
public final class McCalls {

	private McCalls() {
	}

	/** 注册键位：1.21.9 起分类参数从字符串变成 {@code KeyMapping.Category}。 */
	public static KeyMapping keyMapping(String namespace, String translationKey, int keyCode) {
		//? if >=1.21.9 {
		/*return new KeyMapping(translationKey, InputConstants.Type.KEYSYM, keyCode, category(namespace));
		*///?} else {
		return new KeyMapping(translationKey, InputConstants.Type.KEYSYM, keyCode,
				"category." + namespace);
		//?}
	}

	//? if >=1.21.9 {
	/*private static KeyMapping.Category category(String namespace) {
		try {
			return KeyMapping.Category.register(
					net.minecraft.resources.Identifier.fromNamespaceAndPath(namespace, "main"));
		} catch (Throwable t) {
			// 重复注册等情况退回原版「杂项」分类，不让键位注册失败
			return KeyMapping.Category.MISC;
		}
	}
	*///?}

	/** GLFW 窗口句柄：1.21.9 起 {@code getWindow()} 换成 {@code handle()}。 */
	public static long windowHandle(Minecraft client) {
		//? if >=1.21.9 {
		/*return client.getWindow().handle();
		*///?} else {
		return client.getWindow().getWindow();
		//?}
	}
}
