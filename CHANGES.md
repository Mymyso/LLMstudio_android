# EdgeLLM 改动记录（2026-11-29）

本次改动针对三件事：① 让 GGUF 推理真正跑起来（接入 llama.cpp）；② 核实依赖版本是否能同步；③ 修复 ONNX 分支的伪分词器问题。所有改动都应用在原项目结构上，可以直接解压覆盖你本地的项目文件夹（或整个替换）。

## 1. GGUF / llama.cpp 真实推理

**问题**：`llama_jni.cpp` 只是空壳，`eval()` 永远返回空数组；而且更根本的是 `app/build.gradle.kts` 里压根没有 `externalNativeBuild` 配置块——Gradle 从没被告知要去编译 `cpp/CMakeLists.txt`，所以这个 C++ 模块此前连编译都没被触发过。

**改动**：
- `app/src/main/cpp/CMakeLists.txt`：改用 CMake `FetchContent` 在配置阶段从 `https://github.com/ggml-org/llama.cpp` 拉取源码（固定在 `v1.0.0` 标签，llama.cpp 已于 2026-11-13 切换到语义化版本），作为静态库编译进 `libllama_jni.so`。关闭了上游的 examples/server/tests 以减少编译时间。
- `app/src/main/cpp/llama_jni.cpp`：完全重写，调用 llama.cpp 真实 C API（`llama_model_load_from_file`、`llama_init_from_model`、`llama_tokenize`、`llama_decode`、`llama_sampler_chain_*`、`llama_token_to_piece` 等），提供 `nativeLoad / nativeTokenize / nativeEvalPrompt / nativeGenerateNext / nativeTokenToPiece / nativeIsEog / nativeReset / nativeCancel / nativeUnload` 九个 JNI 函数。
- `app/src/main/java/com/example/runtime/LlamaBridge.kt`：改为对接上述新契约，`generateStream` 现在是真正的逐 token 流式生成循环（tokenize → 批量 decode prompt → 循环 sample+decode），不再是摆设。
- `app/build.gradle.kts`：补上缺失的 `externalNativeBuild { cmake { path = ... } }` 和 `ndk { abiFilters += ["arm64-v8a", "x86_64"] }`，否则上面的改动永远不会被构建触发。

**你需要知道的限制**：
- 我（云端代理）没有 Android NDK/交叉编译环境，**没能在本地实际编译验证**这份 C++ 代码。llama.cpp 的 C API 虽然很稳定（本次改动前查证了最新头文件确认函数签名未变），但你在 Android Studio 里第一次 Gradle Sync/Build 时：
  1. 需要联网（CMake 会去 clone 这个 tag 的 llama.cpp 源码，体积较大，首次构建会慢一些）；
  2. 如果编译报错（例如上游在某个点发布里重命名了极少数符号），把报错信息发我，我可以照着错误再调整 `llama_jni.cpp`。
- 想换别的 llama.cpp 版本，改 `CMakeLists.txt` 里的 `LLAMA_CPP_GIT_TAG` 即可。

## 2. 依赖版本核查

查证结论：`AGP 9.1.1`（2026-04 发布，支持到 API 37）、`Kotlin 2.4.21`（当前稳定版）、`Gradle 9.3.1`、`KSP 2.3.5` 这组版本号**互相兼容，没有发现冲突**，不需要改动。之前判断"版本偏新可能同步失败"是过于保守的猜测，查证后撤回——`libs.versions.toml` 不用动。

## 3. ONNX 伪分词器修复

**问题**：`OnnxInferenceEngine.kt` 把 prompt 的每个 UTF-8 字节直接当 token id 喂给模型，对任何用真实子词词表训练的 ONNX 模型都会生成乱码。

**改动**：
- 新增 `app/src/main/java/com/example/domain/engine/HfTokenizer.kt`：实现了与 HuggingFace `tokenizer.json`（BPE + ByteLevel 预处理，GPT-2 系常见格式）兼容的真实编码/解码器，包含标准的字节级 BPE 映射表、合并规则优先级匹配、特殊符号（`<|endoftext|>` 等）识别。
- `OnnxInferenceEngine.kt`：新增 `attachTokenizer()`；有真实分词器时走 `encode`/`decodeToken`/`isEos`，没有时才退回原来的字节级猜测方案（并在代码注释里说清楚这只是兜底，不是推荐路径）。
- `LocalModelEntity` 新增 `tokenizerPath` 字段（Room 版本号 1→2，加了 `fallbackToDestructiveMigration()` 避免开发阶段升级崩溃）。
- `ModelRepository.importTokenizerForModel()`：通过系统文件选择器导入 `tokenizer.json` 并关联到对应模型。
- `UnifiedRuntimeManager.loadModel()`：加载 ONNX 模型时，若该模型有关联的 `tokenizerPath`，自动读取并注入给 `OnnxInferenceEngine`。

**还差一步 UI 挂钩**：`importTokenizerForModel` 这个方法已经可用，但「模型库」页面（`ModelsScreen.kt`）目前还没有一个按钮去调用它——需要加一个"导入 tokenizer.json"的入口（在已导入的 ONNX 模型卡片上）。这个我没有动，因为 `ModelsScreen.kt` 本身很大（24K+字符），为了不引入无关改动风险先没有碰 UI 层；如果你需要，告诉我，我再加这个按钮。

---

## 2026-11-29（第二轮）：输入框乱飞 + 白边 + Backdrop 特性

### 1. 输入框在键盘弹出时"乱飞"（已修复，原因确定）

**根因**：`ChatScreen.kt` 里有两层独立内容——① 可滚动的聊天内容层（包含空状态"本地对话"文案和"导入模型"按钮），② 悬浮在最下面的输入框（玻璃效果 composer）。**只有②自己调用了 `.imePadding()`**，键盘弹出时只有输入框自己往上移，①的内容（包括"导入模型"按钮）原地不动——于是输入框飘到了屏幕中间，和按钮重叠，就是你截图里看到的乱飞效果。

**改动**：把 `.imePadding()` 从输入框自己的 modifier 链上移走，挪到整个 `ChatScreen` 最外层的根 `Box` 上（①②共同的父节点）。这样键盘弹出时，整个内容层和悬浮输入框会**一起**被键盘推高同样的距离，相对位置永远不会错位。另外在 `AndroidManifest.xml` 给 `MainActivity` 补了 `android:windowSoftInputMode="adjustResize"`（Android 官方推荐的配合写法，防止个别机型上系统再做一次重复的窗口调整）。这个修复逻辑是确定的，不依赖任何没验证过的第三方库细节。

### 2. 白边（第一轮的写法有 bug，第二轮已用官方源码核实并修正）

深色背景下输入框和底部分段导航条边缘那圈浅色细线，是 Backdrop 库自带的"玻璃高光描边"效果（代码里原来所有玻璃组件都写了 `highlight = { Highlight.Default }`，这是模拟玻璃边缘反光的一条亮边）。

第一轮我把它改成了 `highlight = {}`，并在说明里坦白这是类推猜测、没验证过。第二轮你发的 `AndroidLiquidGlass-kmp.zip` 里其实只包含了仓库的 `androidApp` 外壳模块（启动器 Activity + 图标），真正有 Highlight/Shadow 源码的共享库模块不在这个压缩包里——所以我换了个办法，直接从 Maven Central 下载了 Backdrop 官方发布的 `backdrop-android-2.0.1-sources.jar`（库真正编译发布的源码）核实。

**结果：第一轮的 `highlight = {}` 确实是错的，会编译报错**——`highlight` 参数的真实类型是 `(() -> Highlight?)?`（一个返回 `Highlight?` 的函数，或者整个传 null），不是"调用几个效果函数"那种写法；`{}` 是一个返回 `Unit` 的空代码块，类型不匹配。现在已经改成库源码里确认过的正确写法——直接传 `highlight = null`，这是官方设计里"完全关闭高光描边"的方式，比传一个返回 null 的函数还更省性能（直接跳过整个高光绘制节点）。这一条现在是照着库自己编译发布的源码改的，不是猜的。

### 3. "把特性加进来"——用官方源码找到了真实能加的特性

代码检查后确认：输入框、顶部药丸按钮、底部导航条、侧边导航栏本来就都在用 Backdrop 真实的效果（`vibrancy()`、`blur()`、`lens()`），不是摆设。但对照官方源码后发现，`lens()` 这个折射效果函数其实支持两个项目完全没传过的参数：

- `chromaticAberration: Boolean`：在折射边缘加真实的 RGB 色散（边缘微微泛红蓝的"色差"），这正是苹果真实 Liquid Glass 材质最标志性的视觉特征之一。
- `depthEffect: Boolean`：让折射看起来像更厚的一块玻璃，效果更强烈。

已经把 `chromaticAberration` 接入 `liquidGlass()` 和底部导航/侧边栏的玻璃效果，**默认开启**；`depthEffect` 保持默认关闭（效果比较抢眼，不确定你是否想要，想开的话告诉我）。这是从库源码里确认存在、确认能用的真实特性，不是猜的。

库里还有一些目前完全没用到的能力，如果你想继续加：
- `innerShadow`：内凹阴影效果（`drawBackdrop` 的参数之一，项目目前没传过），玻璃表面会有一种"按压凹陷"的厚度感。
- `Highlight.Ambient` / `HighlightStyle.Plain`：高光的另外两种风格（不是直接关掉，是换一种更柔和的高光），如果去掉白边后觉得玻璃边缘太"素"，可以考虑换成 `Ambient` 风格而不是完全没有高光。
- `colorControls(brightness, contrast, saturation)` / `opacity(alpha)`：更细粒度的颜色调整效果，在 `vibrancy()` 基础上可以叠加。

要不要加这几个，或者先这样就行，你说。

---

## 2026-11-30（第三轮）：三个特性都加上了

都是照着上一轮核实过的 `backdrop-android-2.0.1-sources.jar` 源码接的，不是猜的：

**1. `innerShadow = { InnerShadow.Default }`**：加到了输入框、顶部药丸按钮、底部导航条、侧边导航栏的玻璃效果里（`drawBackdrop` 本来就支持这个参数，项目之前没传过）。玻璃表面现在会有一圈柔和的内凹阴影，读起来像"按压进玻璃"的厚度感，而不是纯色块加个模糊。

**2. `highlight = { Highlight.Ambient }` 代替完全无高光**：上一轮直接关掉高光（`null`）解决了"白边"问题，但代价是玻璃边缘完全没有反光，会显得比较平。查源码发现 `Highlight.Default` 用的是 `HighlightStyle.Default`——一条固定 45° 角度、`BlendMode.Plus`（强制叠加变亮）的定向反光线，这正是之前读起来像"一条白边"的原因。换成 `Highlight.Ambient` 后用的是 `HighlightStyle.Ambient`：从四周柔和过渡，混合模式是普通的 `SrcOver`（正常叠加，会被底下的深色玻璃自然压暗），强度也更低（0.38 vs 0.5 的 alpha）。这样边缘会有一点存在感，但不会再像一条突出的白线。如果重新装回去后你觉得还是太显眼，告诉我，可以单独某个组件再换回 `null`。

**3. `depthEffect = true`**：加到了 `liquidGlass()` 的默认值和底部导航/侧边栏的 `lens()` 调用里。这是 `lens()` 的第三个参数，库本身默认是关闭的（`false`），我把它设成项目里的默认开启——折射会更强烈，看起来更像一块有厚度的实体玻璃，而不是单纯模糊+微弱变形。这个效果比前两个更明显，如果装上以后觉得太夸张、分心，告诉我，可以把某个组件单独调回 `depthEffect = false`（函数签名里默认值仍可以按组件覆盖）。

**注意事项**：
- 侧边栏里"选中项"的那个小圆角高亮背景（`LiquidGlassNavRail` 里 `item.selected` 分支）我**没有**加 `innerShadow`，因为那块区域很小，内凹阴影在这么小的面积上容易糊成一团看不清，只加了 `highlight = { Highlight.Ambient }`。底部导航条里同样大小的"选中项高亮"（`LiquidGlassBottomBar`）也是同样处理。如果你想要这两处也加内凹阴影，告诉我，一行代码的事。
- 这三处修改都在同一个文件（`LiquidGlassSurface.kt`）里，没有改动其他文件，风险范围很小。

这一轮全部是照着官方源码接的真实参数，不存在"类推猜测"的部分了。装上之后如果某个地方效果不是你想要的方向（太浓/太淡/太厚），把截图发我，照着调整会比我在这边凭空猜数值快很多。
