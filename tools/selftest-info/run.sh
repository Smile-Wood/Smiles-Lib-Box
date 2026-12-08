#!/usr/bin/env bash
# Info 的纯逻辑自检：不需要游戏、不需要 Gradle 插件，直接 javac + java 跑一遍。
#
# 覆盖的是「状态机对不对」，不是「像素好不好看」：
# show 顺序 / change 是否静默 / feed 有没有自动调度 / L·R 标记 / 文字到期 / 宽度下限。
# 渲染那部分只能在游戏里用 /showtestinfo 目视验收。
#
# 用法：bash tools/selftest-info/run.sh
set -euo pipefail

cd "$(dirname "$0")/../.."

JAVAC="${JAVAC:-javac}"
JAVA="${JAVA:-java}"
# 优先用与本库一致的 JDK 21；找不到就退回 PATH 上的
for candidate in "/c/Program Files/Java/latest/jdk-21/bin" "$HOME/.gradle/jdks"/*/bin; do
	if [ -x "$candidate/javac" ]; then
		JAVAC="$candidate/javac"
		JAVA="$candidate/java"
		break
	fi
done

OUT="${TMPDIR:-/tmp}/libbox-info-selftest-$$"
mkdir -p "$OUT"
trap 'find "$OUT" -type f -delete 2>/dev/null; rmdir "$OUT" 2>/dev/null' EXIT

# 输出是中文。Windows 控制台默认 GBK，而 JVM 写 UTF-8 会花屏 ——
# -Dfile.encoding 改不动已经建好的 stdout 编码器，所以先用 chcp 切到 65001。
if command -v chcp.com >/dev/null 2>&1; then
	chcp.com 65001 >/dev/null 2>&1 || true
fi

"$JAVAC" -encoding UTF-8 -d "$OUT" \
	src/main/java/smile_libbox/api/ui/UiText.java \
	src/main/java/smile_libbox/api/hud/Info.java \
	tools/selftest-info/InfoSelfTest.java

"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" \
	smile_libbox.api.hud.InfoSelfTest
