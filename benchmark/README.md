# 旧版 Java 引擎与 APK 中的 Pikafish 对照测试

## 比较对象

- 旧版对手使用原始 `Engine.java`，校验值见 `baseline.sha256`。
- 本轮测试直接使用从安装包提取的 `lib/x86_64/libpikafish.so` 和 `assets/pikafish.nnue`。引擎报告的版本为 Pikafish `dev-20261224-74587598`，编译目标为 Android 26 x86_64，工具链为 NDK r29。
- 两套引擎在 Linux x86-64 主机上运行。Android 版引擎为静态链接的可执行文件，可直接在本次主机上启动。主机报告的处理器型号为 AMD EPYC 9V74，Java 环境为 OpenJDK 21。未在安卓手机上执行这组对局。

## 测试方法

- 固定八种开局，各交换一次红黑，共 16 局。手工选择开局时兼顾常见与非对称局面，未依据引擎评分筛选。每盘从指定局面开始，均为红先。
- 两边各用一个搜索线程，每步目标时间 120 毫秒。Pikafish 使用 16 MiB 置换表，每盘前执行 `ucinewgame`。Java 引擎保持原实现。两边轮流运算，正式测试前分别预热。用时按实际调用测量，包含进程通信或虚拟机开销，可能高于或低于目标值。
- 模拟仅有截图的分析方式。两边收到相同的当前棋盘信息和行棋方，均不传历史走法。计步器在每个 FEN 中固定为 `0 1`，裁判独立记录走法和重复局面。
- 仅在将死或困毙时计胜。若相同棋盘和行棋方出现第三次、连续 120 步未吃子或开局后达到 180 步，保留为未决，不凭估值判胜负，也不判长将长捉责任。一步指一方走一次。
- Java 规则模块逐步检查合法性。赛后用独立 Python 脚本重放每盘，核对全部局面、行棋方及终止条件，并调用 Pikafish 的 `go perft 1` 复核每一步和终局合法着数，用 `d` 检查终局是否被将军。

## APK 引擎实测结果

Pikafish 在 16 局中取得 **16 胜、0 负、0 局未决**，执红胜 8 局，执黑胜 8 局。所有对局均以将死对方结束。八条预设开局共 54 步，对战共 766 步，全部通过合法性复核。

| 开局 | Pikafish 执红 | Pikafish 执黑 |
| --- | --- | --- |
| 中炮对屏风马 | 胜，47 步 | 胜，50 步 |
| 仙人指路 | 胜，25 步 | 胜，66 步 |
| 飞相 | 胜，45 步 | 胜，46 步 |
| 列手炮 | 胜，37 步 | 胜，54 步 |
| 边兵换卒后出车 | 胜，53 步 | 胜，46 步 |
| 边马 | 胜，47 步 | 胜，62 步 |
| 炮换马 | 胜，29 步 | 胜，42 步 |
| 红方先丢一兵 | 胜，75 步 | 胜，42 步 |

表中步数从预设开局结束后起算。正式对战共耗时 87.68 秒，连同启动与预热为 92.97 秒。Pikafish 的单步耗时中位数为 123.24 毫秒，Java 引擎为 120.95 毫秒。

## Linux 编译版本的独立记录

另用相同提交、同一 NNUE 文件、相同开局及时间设置，测试了单独编译的 Linux x86-64 版本。该轮取得 14 胜、0 负、2 局重复未决，共 838 步。该轮记录单独存放于 `host-reference/`，未并入上表。

以上测试只比较特定样本与用时下的走法。无法据此换算等级分、确定与其他顶尖引擎的排名，或推算手机 ARM 版本的速度、棋盘识别准确率。

## 复核与复跑

使用允许执行本地二进制的 Linux x86-64 环境。校验和棋谱复核需要 Python 3.8 或更高版本，完整复跑还需要 Bash、GNU coreutils、完整 JDK 17 或更高版本。以下命令从本说明所在目录执行，假设上级目录是含有 `app/` 的源码根目录。若目录结构不同，请将 `..` 替换为实际源码根目录或 APK 路径。

```bash
# 只比对安装包或项目内的引擎与权重
python3 replay.py .. --check

# 独立重放已记录棋谱并逐步检查合法性
python3 replay.py ..

# 重新对战 16 局并检查新生成的棋谱
python3 replay.py .. --match
```

也可以直接指定安装包，比如 `python3 replay.py ../Yijian-0.2.0.apk`。脚本会先核对引擎与权重的大小和 SHA-256，仅在两个文件均与测试记录相符时运行。对局结果输出到 `rerun/`，保留 `recorded/` 中的原始记录。时间制搜索受机器性能和运行负载影响，复跑走法、耗时及胜负可能变化。

如需比较自行编译的其他兼容 UCI 引擎，可执行 `bash play.sh ../engine/pikafish ../engine/pikafish.nnue 120`。请将两个示例路径替换为实际路径，均相对 `play.sh` 所在目录解析。复核使用了 Pikafish 的 `go perft 1` 与 `d` 命令。

## 文件说明

| 文件 | 内容 |
| --- | --- |
| `MatchBench.java` | 开局、UCI 通信、行棋、计时及裁判逻辑 |
| `Engine.java` | 旧版 Java 对手的源代码，仅供测试 |
| `replay.py`、`play.sh`、`verify.py` | 校验文件、对战和独立复核 |
| `recorded/result.txt` | 八个开局的走法与 FEN、各局终局及耗时汇总 |
| `recorded/games.tsv` | 每步的引擎、起止坐标、时间、行棋前 FEN 和分析 |
| `recorded/uci.log` | Pikafish 完整命令与响应，含预热 |
| `recorded/verified.txt` | 逐步合法性复核及终局检查 |
| `recorded/engines.sha256` | 实测文件的 SHA-256，原始记录中的路径对应测试时的解包目录 |
| `host-reference/` | Linux 编译版本的同格式记录 |

## 安卓和桌面引擎在相同深度的对照

从上文的 8 个开局各取 3 个局面，分别为开局设定完毕时，以及双方交换红黑的两盘棋各走完 15 着时。共 24 个局面。文件中 start 表示开局，red 和 black 表示后续局面所属对局中皮卡鱼执哪一方。每个局面均独立清空缓存，以单线程、16 MiB 置换表、深度 12 层和随包的同一网络计算。三个可执行文件分别为 Linux 桌面版、APK 中的 x86_64 版和 APK 中的 ARM64 版（QEMU Cortex-A76 用户态模拟）。三者均为同一份上游提交。

三个版本在这 24 个局面上的首选着法、估值、搜索节点数完全一致，详见 `depth/` 下的三个 TSV 文件。该结果用于核对移植正确性。同样用时下各设备能达到的深度可能不同。

复核时在 Linux 的本目录执行以下命令。引擎路径需使用绝对路径，目录含空格时保留引号。桌面版可用相同提交配套的 Linux 构建替换。

```bash
chmod +x ../app/src/main/jniLibs/*/libpikafish.so
python3 depth.py "$PWD/../app/src/main/jniLibs/x86_64/libpikafish.so" > /tmp/yijian-x86.tsv
python3 depth.py qemu-aarch64 -cpu cortex-a76 "$PWD/../app/src/main/jniLibs/arm64-v8a/libpikafish.so" > /tmp/yijian-arm.tsv
cmp /tmp/yijian-x86.tsv /tmp/yijian-arm.tsv
cmp /tmp/yijian-arm.tsv depth/desktop.tsv
```
