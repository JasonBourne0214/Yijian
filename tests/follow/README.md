# 人机跟练复测

本目录的三份文件是独立的测试棋盘源文件，不属于弈见安装包。棋盘由 Android Canvas 绘制，点击一次前进一着，按固定棋谱循环，不连接任何第三方服务。它只能验证画面处理、标记位置和轮次控制，不模拟天天象棋的计算或平台规则。

旧版测试采用竖屏 540 × 1110 的 Android 9 x86_64 模拟器。可在独立 Android 工程中用 local.board 作为应用 ID 和 namespace，将两个 Java 文件放入对应源码目录，以所附清单启动 Practice。使用 Android Gradle Plugin 8 时请移除测试清单中的 package 属性，改由模块配置提供。启动参数 step 为初始步数（0 到 20），flip 为是否旋转棋盘。

## 0.6.0 复测

新版本使用 720 × 1560 的 Android 14 模拟器。下列命令需先在专用测试设备安装测试棋盘，启动弈见并授权共享屏幕。首次显示标准开局或红方刚走一手的画面后应自动识别。

```sh
# 黑方在下，红刚走一手
adb shell am start -n local.board/.Practice --ez flip true --ei step 1
# 弹窗遮挡，去掉 cover 后应自动恢复
adb shell am start -n local.board/.Practice --ei step 8 --ez cover true
adb shell am start -n local.board/.Practice --ei step 8
# 另一种配色并下移 48 个基准单位
adb shell am start -n local.board/.Practice --ez cool true --ei offset 48
# 已学习原皮肤后，无标记进入第 13 手，下一步由合法变化恢复轮次
adb shell am start -n local.board/.Practice --ei step 13 --ez plain true
adb shell am start -n local.board/.Practice --ei step 14 --ez plain true
```

参数按单次启动设置，每次需要重新传入。可用 `--ez mate true` 打开四步杀。若提示待判轮次，确认轮到下方红棋后点「轮我」。打开「先想后看」后检查只显示评分或步杀，点「支招」显示三招，再走一步应隐藏。

## 旧版复测步骤

1. 启动弈见并手动同意悬浮窗和系统共享。切到测试棋盘标准开局。
2. 点「校准」，确认红方在下，检查两角的车是否套准。图像坐标应接近 (38,274) 与 (502,796)。
3. 0.4.0 直接点「执红」（0.3.0 选择「跟练」和「我执红」），等出现箭头。点击棋盘一次，检查红方提示消失并等待电脑。再点一次，检查新提示能否自动显示。
4. 快速连续点两次，检查能否在漏掉中间一帧的情况下识别两步变化。点「暂停」，继续走子，检查不会出现新提示。
5. 退出并关闭共享。用 flip 启动测试棋盘后还可选择执黑进行测试。

可用下面的参数复测抬子动画和预计算。先在标准开局完成校准并选定执红，然后运行第一条命令。红炮在原位上方持续浮动，跟练应保持开局。轻触一次让红炮平中，再轻触一次走黑马。第二条命令可直接显示两步后的盘面。

```sh
adb shell am start -n local.board/.Practice --es lift h2 --es moves h2e2,b9c7 --ei step 0
adb shell am start -n local.board/.Practice --es moves h2e2,b9c7
```

`lift` 为标准 UCI 坐标，翻转棋盘时不用改变。轻触棋盘即清除抬起效果。`moves` 接受以逗号分隔的走法序列，默认显示指定序列的末局，也可用 `step` 指定从哪一步开始。测试棋盘不检查走法是否合法。沙盘每次启动时都可重新指定参数。

纯 Java 回归使用工程根目录的 bash tests/run.sh。PracticeTurnsTest 检查合法一步、两步、模糊路径、吃子、回吃和非法跳变。PracticeProbeTest 使用程序生成的原始像素缓冲区，检查行填充、透明度、棋盘方向、稳定帧和失败重试。

开启 `adb shell am start -n local.board/.Practice --ez mate true` 显示与 PikaTest 一致的四步杀残局。切换测试局面前先暂停，确认是红方走后再点「执红」。点棋盘逐着推进，或通过 `--ei step 2` 直接指定已走的半回合数。
