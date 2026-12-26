# JJ 象棋截图回归测试

这组可选测试使用本地的 1 张开局图和 3 个中局动图。测试代码不联网，源码包和应用均不附带这些素材。

## 准备样本

样本来自小米游戏中心的《JJ象棋》介绍。可查阅[开局图关联文章](https://game.xiaomi.com/viewpoint/1543958016_1727516722490_149)和[中局动图原文](https://game.xiaomi.com/viewpoint/1543958016_1768291906395_149)。按下表保存原文件，保持尺寸与编码。请勿加边、裁切或重新压缩。

| 本地文件名 | 原图 | 尺寸 | 用途 |
| --- | --- | --- | --- |
| opening.jpg | [标准开局](https://pic.kts.g.mi.com/18cd41fccdd629657c78817ad053b0fb5042241228747300727.jpg) | 400 × 433 | 红方在下，校准模板 |
| middle1.gif | [中局一](https://pic.kts.g.mi.com/ec5af91d720ff565c836484565fc04bc1937659155645501975.gif) | 474 × 639 | 黑方在下，含选中标记 |
| middle2.gif | [中局二](https://pic.kts.g.mi.com/96dcfd261a332aebabfe8c54246b2c583672533298572877702.gif) | 474 × 639 | 黑方在下，含可走位置标记 |
| middle3.gif | [中局三](https://pic.kts.g.mi.com/0c8582d3743bd50b13a190ddc6ad913e8423532483622217274.gif) | 474 × 639 | 黑方在下，含红绿标记 |

## 运行

在项目根目录使用 Bash 与 JDK 17 或 21。将第一行改为存放这四个文件的目录。

```bash
samples="$HOME/jj-samples"
(
  set -eu
  out="$(mktemp -d)"
  trap 'rm -rf "$out"' EXIT
  java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" \
    app/src/main/java/cn/yiju/xiangqi/{Vision,PracticeProbe,Engine,PracticeTurns}.java tests/jj/JjBoardTest.java
  java -Djava.awt.headless=true -cp "$out" cn.yiju.xiangqi.JjBoardTest \
    "$samples/opening.jpg" "$samples/middle1.gif" "$samples/middle2.gif" "$samples/middle3.gif"
)
```

逐格检查使用每个 GIF 的第 0 帧。开局使用自动定位，训练后保存并重新加载内存中的模型。三张中局共用手动标定的左上角和右下角交叉点，坐标为 (30, 95) 和 (445, 549)，单位为像素。

程序按屏幕方向逐格核对整图识别结果，再模拟带行尾填充的安卓 RGBA 画面。每张图片连续输入三次，依次检查画面变化、新局面稳定、局面未变，并核对稳定后裁剪棋盘的识别结果。四行输出均应显示两次 90/90 且待核格数为 0。结果有误时，程序会报告首个差异并以非零状态退出。

中局一、三再逐帧检查红绿标记变化，分别有 36、31 帧。最后一行应显示 `Animation OK  23 raised and 17 landed frames, 21 sampling paths`。测试逐帧读取第二段动图的全部 43 帧。第 0 到 22 帧中，选中的黑车在原位附近放大、上下浮动。旧版曾在第 6 帧把它读为黑卒。新版要求这 23 帧和落定后的 17 帧各自 90 格全部匹配且无待核格。第 23 到 25 帧正在走子，不使用单帧识别结果确认新棋局。再按每 1 至 6 帧采样一次，遍历各个起始偏移，共 21 种组合，要求都能确认黑车落点且不提前确认途中位置。另与第三段动图开头对照，验证黑车移动、红车应对各一步，以及两次识别间走了两步时的轮次判断。

无外部样本时可执行 `bash tests/run.sh`。其中 `PracticeProbeTest` 使用程序绘制的红炮、黑炮，在两种朝向下测试连续上浮、放回、再次选中、落子。仅一个棋子中心发生变化时，自动跟练可以复核旧局面，仍需稳定画面确认新着。若当前行棋方仅一枚棋子消失或变得模糊，跟练暂时撤下提示，保留上次确认的盘面，等待重读。这个过程不会把缺子局面交给引擎，0.6.0 超过 5 分钟未走子后仅降低检查频率。

开局同时用于训练，只有另外三张中局可用于检验新局面的识别。该测试不涵盖任意取样间隔、其他棋盘主题或安卓真机的屏幕共享。
