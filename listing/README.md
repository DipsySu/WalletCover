<div align="center">

<img src="./icon.png" width="96" alt="钱包卡面图标">

# 钱包卡面

**给 OPPO 钱包里的 NFC 卡换上自己的图片**

![Android 13+](https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white) ![LSPosed](https://img.shields.io/badge/LSPosed-%E6%A8%A1%E5%9D%97-4F8EF7) ![作用域仅钱包](https://img.shields.io/badge/%E4%BD%9C%E7%94%A8%E5%9F%9F-%E4%BB%85%E9%92%B1%E5%8C%85-2BB5A0) ![ColorOS · OPPO 钱包](https://img.shields.io/badge/ColorOS-OPPO_%E9%92%B1%E5%8C%85-1F8A70)

</div>

用自选图片替换 OPPO 钱包（`com.finshell.wallet`）刷卡页里 NFC 卡的卡面。在模块设置页按卡名选图，不用手动改钱包的文件。实测过门禁卡和车钥匙。

<div align="center">
<table>
  <tr>
    <td align="center"><img src="./screenshots/stack.png" width="270" alt="设置页的卡堆预览和卡面列表"></td>
    <td align="center"><img src="./screenshots/single.png" width="270" alt="设置页的单卡预览"></td>
  </tr>
  <tr>
    <td align="center"><sub>卡堆预览</sub></td>
    <td align="center"><sub>单卡预览</sub></td>
  </tr>
</table>
<sub>设置页的离线预览，卡名和图片均为示例。交通卡还没有实机验证。</sub>
</div>

## 功能

<table>
  <tr><td nowrap>🎴 <b>按卡名选图</b></td><td>钱包把卡名传给设置页，选一张卡，再选一张图片。同名的卡一起生效。</td></tr>
  <tr><td nowrap>👀 <b>三种预览</b></td><td>「卡堆预览」模拟刷卡页的叠放效果，有两张以上卡面时可用。「单卡预览」只看当前卡面，「完整图片」按原比例显示整张图。</td></tr>
  <tr><td nowrap>↩️ <b>可以还原</b></td><td>「移除」取消一个卡名的替换，「还原默认」取消全部。</td></tr>
  <tr><td nowrap>🔒 <b>只动卡面</b></td><td>在钱包本地保存图片并改写卡面地址，用辅助表和触发器维持替换。不读写卡号、余额和交易记录。没有申请网络权限。</td></tr>
</table>

## 安装与启用

> 装过 KernelSU 版「钱包卡面」（`wallet-cardcover`）的话，请先停用或卸载旧版。两个版本会改同一个钱包数据库，不要同时启用。

1. 从 LSPosed 仓库或 [GitHub Releases](https://github.com/Xposed-Modules-Repo/io.github.dipsysu.walletcover/releases) 下载并安装 **APK**。模块没有桌面图标。
2. 在 LSPosed 中启用「钱包卡面」，作用域**只勾选钱包**（`com.finshell.wallet`）。
3. 强行停止钱包，打开 **LSPosed → 模块 → 钱包卡面 → 设置**，再打开一次钱包。
4. 回到设置页，状态行显示「钱包上次读取」即表示已连通。

## 换卡面

1. 点右上角「添加」，从钱包传来的卡名里选一张卡，再选图片。
2. 重新打开钱包，刷卡页就会显示新卡面。

> **修改后请重新打开钱包，查看最新卡面。**

- **卡名**　列表为空时可以手动输入，卡名要和钱包里显示的完全一样。同名的卡会用同一张图片。
- **图片**　长边超过 1600 像素会缩小，统一存成 PNG。模块不裁剪，建议先把图片裁成卡片比例。
- **换图和移除**　都按完整卡名生效，同名的卡会一起更换或取消。
- **还原默认**　确认后取消全部替换，钱包里的卡片和相册里的原图都不受影响。重新打开钱包后，有原卡面记录的卡会恢复原图。没有记录的卡可能继续显示最后一张图片，直到钱包自己刷新。同名卡各自恢复自己的原卡面。从 1.0.0 升级前就已换图的同名卡，在钱包刷新之前可能恢复成同一张。

## 停用或卸载

> **先还原，再停用。** 直接停用模块不会还原已经换上的卡面。

1. 在设置页点「还原默认」并确认。
2. 打开一次钱包，确认卡面已经恢复。
3. 再到 LSPosed 停用模块，或卸载。

## 兼容性

| 状态 | 适用范围 |
| --- | --- |
| 🟢 **已实测** | OPPO Find X9 Pro（PLG110），ColorOS 17.0.2.301（Android 17），钱包 5.53.0，LSPosed 2.2.3。门禁卡和车钥匙在刷卡页均能显示自选卡面。 |
| 🟡 **理论兼容** | 其他 OPPO、一加和 realme 机型可尝试。需要 Android 13 及以上，钱包包名为 `com.finshell.wallet`，且卡片数据表和字段与实测版本一致。 |
| ⚪ **待验证** | 其他钱包版本，以及交通卡、银行卡的刷卡页。 |

即使品牌和系统版本相同，钱包更新也可能改变数据库结构。「卡包」列表的缩略图来自服务器，不会被替换。

**恢复功能的测试范围**　「移除」和「还原默认」仅在 Android 14 模拟器和真实数据库副本上验证过，尚未在实机钱包中验证。

## 反馈

欢迎在 [Issues](https://github.com/DipsySu/WalletCover/issues) 分享机型、系统版本、钱包版本、卡片类型和实际效果。如有异常，请补充复现步骤。请勿公开卡名、卡号或门禁信息。

<div align="center">
<sub><a href="https://github.com/DipsySu/WalletCover">源码</a> · <a href="https://github.com/DipsySu/WalletCover/blob/main/listing/PRIVACY.md">隐私说明</a></sub>
</div>
