# 钱包卡面 WalletCover

用自选图片替换钱包（`com.finshell.wallet`）里 NFC 卡的封面。它是一个 LSPosed 模块 APK，在模块设置页里按卡名选图。前身是 x9p-ksu-modules 仓库里的 KernelSU 模块 `wallet-cardcover`，那一版用 root 脚本在开机时改钱包数据库，图片要按卡名放进 `/sdcard/WalletCovers`。

**版本 1.0.0** · **LSPosed 模块 APK** · **Android 13 及以上**

## 安装

1. 先在 KernelSU 里停用或卸载 KernelSU 版「钱包卡面」。两个版本都往钱包数据库写封面，不要同时启用。本模块第一次生效时会接手并清掉旧版留下的触发器。
2. 构建并用系统安装 `dist/WalletCover.apk`。它没有桌面入口。
3. 在 LSPosed 中启用「钱包卡面」，作用域只勾选 **钱包**（`com.finshell.wallet`）。
4. 停止钱包，打开 **LSPosed → 模块 → 钱包卡面 → 设置**，再打开钱包。回到设置页，状态行显示「钱包上次读取」即表示已连通。钱包第一次读取之前，强行停止钱包会丢掉授权，重新打开一次设置页即可。

## 使用

在设置页点右上角「添加」。钱包读取过一次后，这里会列出钱包里的卡名，直接选一张，再选图片。列表里没有时可以手动输入，卡名要和钱包里显示的完全一样。页面顶部按钱包刷卡页的样子画出卡堆，点列表里的一张卡可以切换预览。

- 图片长边超过 1600 像素会缩小，统一存成 PNG。没有裁剪，建议自己先裁成卡片比例。
- 修改后重新打开钱包生效。钱包在后台时，改动大约十秒后写入。
- 「换图」替换图片，「移除」取消替换。移除后再打开一次钱包，封面换回钱包自己的图。全部移除后，模块在钱包数据库里建的表和触发器也会一并清除。

**完全恢复**　先在设置页移除全部卡面，打开一次钱包，再在 LSPosed 中禁用或卸载模块。直接禁用模块不会还原已经写入的封面。

从 KernelSU 版接手的卡，原来的服务器封面地址已经被旧版覆盖，删除后会保留最后一张图片，直到钱包自己刷新这张卡。

## 工作方式

模块只 hook 框架的 `SQLiteDatabase.openDatabase`，不依赖钱包的私有类。钱包打开自己的 `wallet` 数据库后，[CoverSync](app/src/main/java/io/github/dipsysu/walletcover/CoverSync.java) 在后台线程里做三件事。

1. 通过只读授权从模块读取卡面列表，把图片复制到钱包的 `files/cardcovers/`。
2. 在一个事务里执行 [CoverSql](app/src/main/java/io/github/dipsysu/walletcover/CoverSql.java) 生成的语句。写 `NFC_CARD.CARD_IMG` 和 `ENTRANCE_CARD` 的三个图片字段，并用触发器挡住钱包同步时改回服务器封面。被替换的原值存在 `lsp_card_cover` 和 `lsp_entrance_cover` 里，用于恢复。
3. 把钱包里的卡名报给模块设置页，供选择。

读不到模块设置时什么都不改。卡名只保存在本机的模块私有数据里。清单没有声明网络或存储权限，日志不含卡名和路径。

## 构建与测试

需要 JDK 17 或更新版本和 Android SDK（platform 与 build-tools）。不用 Gradle。

```bash
./build.sh --test
```

首次构建会下载并校验 Xposed API 82，只用于编译。产物是 `dist/WalletCover.apk`，默认使用本机 `~/.local/share/x9p-ksu-modules/signing/development.p12` 开发签名，覆盖安装需要同一个签名。正式签名、GitHub 构建和发布步骤见 [签名与发布](docs/SIGNING.md)。

改版本号时同时改清单的 `versionName`、`versionCode` 和 `Contract.VERSION`，构建脚本会检查两处一致。

`tests/sql_test.py` 在仿造的钱包表上跑同一套语句，检查替换、同步回写被挡住、换图、删除恢复，以及从 KernelSU 版接手。

## 实测范围

| 项目 | 情况 |
| --- | --- |
| Find X9 Pro（PLG110_17.0.2.301），钱包 5.53.0，LSPosed 2.2.3 | 注入钱包主进程，读取设置并上报卡名，从 KernelSU 版接手 6 张卡。刷卡页（开门、车钥匙卡堆）显示自选卡面。钱包同步服务器数据时被触发器挡回，并记下了原封面地址 |
| 卡包列表 | 「卡包」页的小缩略图用的是服务器数据，不读 `CARD_IMG`，这里仍是钱包自己的图 |
| 模拟器 Android 14 | 用同包名的替身应用运行 `CoverSync`，验证了授权、读取、复制、写库、强行停止后重读和删除恢复 |

删除后的恢复只在模拟器和真数据库的副本上验证过，没有在真钱包上执行。
