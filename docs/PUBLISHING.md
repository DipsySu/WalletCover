# LSPosed 收录与发布

模块有两个下载渠道，用的是同一个 APK。

| 渠道 | 怎么发 | 给谁用 |
| --- | --- | --- |
| 本仓库的 [Releases](https://github.com/DipsySu/WalletCover/releases) | 推 `版本码-版本名` 标签，由 Actions 签名并发布，见[签名与发布](SIGNING.md) | 从 GitHub 直接下载 |
| `Xposed-Modules-Repo/io.github.dipsysu.walletcover` | 本机运行 `scripts/publish-lsp.sh --publish` | LSPosed 管理器里的仓库 |

官方模块仓库只放介绍和安装包，不放源码。不要把本仓库的 origin 改到那个地址。

## 首次申请

1. 核对 [listing/](../listing/) 里的介绍、摘要、隐私说明和截图，确认没有真实的卡名、卡号或账号信息。这个目录会原样成为官方模块仓库的内容。
2. 按[申请草稿](../distribution/submission.md)在[官方表单](https://modules.lsposed.org/submission/)提交。申请会生成公开 Issue，机器人随后建好仓库并发出邀请。
3. 接受维护邀请后，在模块仓库的 GitHub 首页编辑 About。LSPosed 会把 Description 显示为模块名。发布脚本接受原名「钱包卡面」，也接受以「钱包卡面 · WalletCover｜」开头、后面带有功能说明的简介。

当前使用的 Description 为「钱包卡面 · WalletCover｜自定义 OPPO 钱包 NFC 卡面，支持门禁卡、车钥匙换图、卡堆预览与一键还原（ColorOS）」。

## 发布一个版本

先让本仓库的 Release 发出来，再同步到官方模块仓库。

```bash
# 只检查，不改动任何东西
./scripts/publish-lsp.sh
```

```bash
# 这条命令会对外发布
./scripts/publish-lsp.sh --publish
```

脚本从本仓库的 Release 下载 APK，核对校验值、签名证书、包名和版本号，再把 `listing/` 推到官方模块仓库，并用 `distribution/notes/` 里对应版本的说明创建 Release。同名 Release 已存在时会停下，不覆盖。提交使用 GitHub 的 noreply 邮箱。

[官方收录条件](https://github.com/Xposed-Modules-Repo#readme)要求非空的仓库简介、格式为 `版本码-版本名` 的标签和至少一个带 APK 的 Release。全部满足后三个工作日内会出现在 LSPosed 仓库里。
