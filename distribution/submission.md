# 钱包卡面首次申请

使用 GitHub 账号 `DipsySu` 进入 [LSPosed 官方提交页](https://modules.lsposed.org/submission/)，选择提交新模块，填写 `io.github.dipsysu.walletcover`。下方内容可用于预览和核对即将公开的 Issue。

## 标题

```text
[submission] io.github.dipsysu.walletcover
```

## 正文

钱包卡面（WalletCover）用自选图片替换 OPPO 钱包（`com.finshell.wallet`）里 NFC 卡、门禁卡和车钥匙的卡面。在模块设置页按卡名选图，可预览卡堆效果，并可一键还原默认卡面。作用域仅需钱包，支持 Android 13 及以上。模块没有网络权限，不读取卡号和支付信息。

WalletCover replaces the cover images of NFC cards, access cards and car keys in OPPO Wallet (`com.finshell.wallet`) with pictures you choose. Covers are picked by card name on the settings page, with a preview of the card stack and a one-tap restore. It targets only the wallet app on Android 13 and later. The module has no network permission and does not read card numbers or payment data.

源码 / Source: https://github.com/DipsySu/WalletCover

## 提交后

1. 接受[模块仓库邀请](https://github.com/Xposed-Modules-Repo/io.github.dipsysu.walletcover/invitations)，在 GitHub 网页把仓库 Description 设为 **钱包卡面**。这一步只能在网页上做。
2. 按[发布说明](../docs/PUBLISHING.md)先预览，再发布介绍和安装包。
3. 在 [LSPosed 仓库](https://modules.lsposed.org/)搜索模块名。只创建仓库不会触发收录，要有简介和带 APK 的 Release。
