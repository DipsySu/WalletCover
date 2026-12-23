# 签名与发布

普通开发构建不需要任何配置。`./build.sh` 使用本机的开发密钥，产物是 `dist/WalletCover.apk`。

正式包使用单独的发布密钥，证书指纹固定在 [release-info.sh](../scripts/release-info.sh) 的 `RELEASE_CERT_SHA256`。签名不符时构建会中断。开发包和正式包的包名相同、签名不同，不能互相覆盖安装，切换时要先卸载，卡面需要重新选择。

## 发布密钥

发布密钥是一个加密的 PKCS#12 文件。建议把它作为 `release.p12` 附件、口令作为密码字段，连同别名和证书指纹一起保存在 1Password 的一个条目里，并另外保留一份加密备份。丢失密钥后只能换新签名，已安装的正式包无法再覆盖更新。

证书指纹可用 `apksigner verify --print-certs` 从已签名的 APK 读出，它与 APK 文件自身的 SHA-256 不同。更换密钥后要同时更新 `RELEASE_CERT_SHA256` 和下文的三个仓库 Secret。

## 在本机用 1Password 签名

安装 1Password 桌面版与 [1Password CLI](https://developer.1password.com/docs/cli/app-integration/)，在桌面版「设置 → 开发者」中启用 CLI 集成。在仓库外创建 `~/.config/walletcover/signing.env`，里面只有引用，没有密钥本身。

```
KEYSTORE_REF=op://Personal/WalletCover Android/release.p12
PASSWORD_REF=op://Personal/WalletCover Android/password
KEY_ALIAS=walletcover
```

然后运行以下命令，并批准 1Password 的授权请求。

```bash
./scripts/sign-1password.sh --test
```

[脚本](../scripts/sign-1password.sh)用 [op read](https://developer.1password.com/docs/cli/reference/commands/read/) 把附件写到仅当前用户可读的临时目录，用 [op run](https://developer.1password.com/docs/cli/reference/commands/run/) 把口令作为环境变量交给构建进程，结束时删除临时目录。产物是 `dist/release/WalletCover-<版本>.apk` 和同名 `.sha256`。请只在可信的本地代码和工具链上使用正式密钥。

不用 1Password 时，也可以直接指定仓库外的密钥库，口令由 apksigner 在终端提示输入。

```bash
KEYSTORE="$HOME/signing/walletcover-release.p12" KEY_ALIAS=walletcover ./build.sh --test
```

## 在 GitHub 上构建

[工作流](../.github/workflows/build.yml)在 Ubuntu 运行器上直接调用 `build.sh`。

| 触发 | 结果 |
| --- | --- |
| 推送 `main` 或提交 PR | 运行测试，构建开发签名包，保存为 `WalletCover-development`。密钥在运行器上临时生成，这个包不能覆盖已安装的版本 |
| 在 Actions 页手动运行 | 测试通过后用发布密钥签名并核对证书指纹，保存为 `WalletCover-release` |
| 推送 `版本码-版本名` 标签（如 `1-1.0.0`） | 同上，并用 `distribution/notes/<标签>.md` 作为说明创建 GitHub Release，附上 APK 和 `.sha256` |

标签必须与清单中的版本一致，对应的发布说明必须存在，否则正式构建会中断。

正式构建读取三个仓库 Secret。在保存有密钥的电脑上用 [GitHub CLI](https://cli.github.com/) 设置一次。下面的写法让 1Password 直接把内容交给 `gh`，不经过屏幕和命令历史。

```bash
op read "op://Personal/WalletCover Android/release.p12" --out-file /dev/stdout | base64 |
    gh secret set RELEASE_KEYSTORE_BASE64 --repo DipsySu/WalletCover
op read "op://Personal/WalletCover Android/password" |
    gh secret set RELEASE_KEYSTORE_PASSWORD --repo DipsySu/WalletCover
gh secret set RELEASE_KEY_ALIAS --repo DipsySu/WalletCover --body walletcover
```

这样会在 GitHub 保存一份加密的发布私钥副本。能向仓库推送标签或修改工作流的人都可以让它签名，请保持仓库私有并只授予自己写入权限。密钥只在正式构建任务的签名步骤中解码到运行器临时目录，步骤结束即删除。测试任务不接触密钥。

## 发布一个版本

1. 更新清单里的 `versionCode` 和 `versionName`，同步 `Contract.VERSION` 和 README 的版本行。
2. 新建 `distribution/notes/<版本码>-<版本名>.md`。
3. 提交并推送，确认 `main` 上的构建通过。
4. 打标签并推送，例如 `git tag 2-1.1.0 && git push origin 2-1.1.0`。
