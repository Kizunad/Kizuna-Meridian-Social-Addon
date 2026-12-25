# 仓库协作约定

- 本仓负责 Minecraft Java 版 26.2 里和人搭话的入口：右键怎么变成搭话、搭话窗、人物登记、他对来客的态度、搭话窗里列哪几件事。
- 本仓不认识任何具体的人、地方和货：人物由各仓登记（`Social.define`、数据包 `social/person/`），地方由各仓登记（`Social.places`），事由各仓登记（`Social.act`）。和剧情、货郎、铺路的接头只在 `bridge/`。
- 搭话的右键排在各仓自己的右键处理后面，别的仓接走的不抢；按种类认人时跳过带别家标签的人（`unless_tagged`）。
- 态度、几时散、指哪条路写成 `rules/` 里的纯函数，带单测。
- 说话手势用 PA-Mobs 的公共交谈动作池；招呼、告辞、指路各有自己的剪辑，不借别的剪辑凑数。
- 哪一段、多少刻、哪只手做，都在 `rules/GestureRules`：招呼按态度挑（平常点头或抬手，提防的打量，胆小见了兵器一缩），告辞欠身或摆手，记仇的扭头不理。平常做那段的手伤了、乏了就打 `_off` 的标签。新加手势先在这里登记刻数。
- 玩家自己的抬手招呼、抱拳告辞在 `talk/Salutes`（PA 的 `SOCIAL_*`），快慢跟两臂力气走，只许放慢。两臂力气只有 `bridge/BodyBridge` 去读身体。
- 告辞时等他把手势做完才放人（`Talk.settled` 加 PA-Mobs 的 `MobIdlePoses.gesturing`），最多等 `TalkRules.PARTING_TICKS`。
- Meridian 各附属按完整装配运行；不添加缺少必需附属时的替代路径。
- 台词交 Gemini 4 起草，界面按钮短词自己写；台词里不出现数字和机制词。
- 简体中文沟通、文档与函数内意图注释；公开标识符用英文。文档唯一编辑源为 `docs/wiki/`。
- 未获授权不提交、推送或远端建仓。许可为 PolyForm Noncommercial 1.0.0。
- 构建、测试一律走 `~/Code/Kizuna-remote-session/scripts/kz`，不直接运行 `./gradlew`。
