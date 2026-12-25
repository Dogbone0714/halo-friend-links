# 友站宇宙 Friend Links Universe

一個 [Halo 2.x](https://www.halo.run) 友站連結外掛。訪客可以自己提交友站，外掛會自動拜訪對方網站，**偵測對方有沒有放上你的連結（反向連結）**，最後把所有友站畫成一張**宇宙網絡圖**，下方則是完整的友站清單。

![友站宇宙頁面](docs/universe.png)

> 這個專案參考了 [halo-sigs/plugin-links](https://github.com/halo-sigs/plugin-links) 的規劃方向，程式碼全部重新設計撰寫。

## 功能

| | |
|---|---|
| 🪐 **宇宙網絡圖** | 本站是宇宙中心，每個友站是一顆星。雙向互連的光線上會有光點來回流動，可拖曳、縮放、懸停查看資訊，手機可雙指縮放。 |
| 🔗 **反向連結偵測** | 定期拜訪對方的友鏈頁，判斷是「雙向互連」、「尚未回連」還是「無法連線」。 |
| 🧭 **自動探索友鏈頁** | 對方沒填友鏈頁網址時，會從首頁導覽列找出「友鏈 / Links / Friends」之類的頁面。 |
| 🌌 **友站之間的連線** | 如果 A 的友鏈頁也連到 B，圖上 A 和 B 之間會出現連線，形成真正的網絡，而不只是一顆中心放射的星。 |
| ✨ **發現的星球** | 多位朋友都連到、但還不是你友站的網站，會以小星點出現（可在設定關閉），方便發現新朋友。 |
| 📮 **自助提交** | 訪客在 `/friends` 頁面填表即可申請。已經放好你的連結的話，可設定為**自動收錄**。 |
| 🛡️ **防濫用** | 蜜罐欄位、每 IP 限流、重複網域檢查；抓取外部網頁時阻擋內網位址（SSRF 防護）、限制轉址次數與回應大小。 |
| 🧩 **主題整合** | 主題可自行提供 `friends.html` 覆蓋內建頁面，或使用 `friendLinkFinder`；網絡圖也能嵌入任何頁面。 |
| 🤖 **AI 管理（MCP）** | 搭配 Halo 官方 MCP Server 外掛，讓 AI 助理查詢、新增與審核友站。 |

## 安裝

1. 從 [Releases](https://github.com/dogbone0714/halo-friend-links/releases) 下載 JAR，或自行建置（見下方）。
2. Halo 後台 → 插件 → 安裝 → 上傳 JAR，啟用。
3. 確認 Halo「外部存取網址」設定正確，外掛會用它的網域判斷「指向本站的連結」。
4. 前台開啟 `https://你的網域/friends`。

需求：Halo **2.21.0 以上**。

## 使用方式

### 後台

左側選單「內容 → 友站宇宙」：

- 分頁切換 **待審核 / 已收錄 / 已拒絕**，一鍵收錄或拒絕。
- 每個友站顯示反向連結狀態、實際檢查的頁面與錯誤原因。
- 「立即檢查反向連結」、「全部重新檢查」。
- 新增 / 編輯友站：名稱、網址、Logo、描述、友鏈頁網址、分組、排序、信箱。

![後台管理](docs/console.png)

### 設定（插件 → 友站宇宙 → 設定）

- **基本設定**：頁面標題、描述，以及「本站的其他網域」（舊網域等，連到這些也算回連）。
- **自助提交**：是否開放；審核方式（偵測到回連就自動收錄 / 一律人工審核）；是否必須填寫友鏈頁。
- **反向連結檢查**：檢查間隔（預設 24 小時）、逾時、是否顯示「發現的星球」及其門檻、要忽略的網域。

### 讓 AI 管理友站（MCP，選用）

安裝 Halo 官方的 [MCP Server](https://github.com/halo-dev/plugin-mcp-server) 外掛（1.3.0 以上，Halo 版本需求以該外掛為準）後，友站宇宙會自動提供下列工具。沒安裝時其他功能不受影響。

| 工具 | 用途 |
|---|---|
| `list_friend_links` | 列出友站，可依審核狀態、回連狀態、關鍵字篩選（不含信箱與留言） |
| `get_friend_link` | 查看單一友站的完整資料與檢查結果（**含聯絡信箱**） |
| `create_friend_link` | 新增友站，預設直接收錄；網域重複會拒絕 |
| `update_friend_link` | 修改名稱、網址、分組、排序等 |
| `review_friend_link` | 收錄、拒絕或退回待審核 |
| `check_backlink` | 立即檢查反向連結 |
| `get_universe_stats` | 各狀態數量與網絡圖統計 |

新工具不會自動加入既有金鑰，請到「工具 → MCP 服務」為存取金鑰勾選要開放的工具。能否呼叫完全由金鑰決定，只想讓 AI 查詢的話，不要勾選新增、修改、審核與檢查。基於安全考量不提供刪除工具，請到後台刪除。

## 給主題開發者

### 覆蓋 `/friends` 頁面

在主題的 `templates/` 放一個 `friends.html`，外掛就會改用主題模板。可用的模型變數：

| 變數 | 說明 |
|---|---|
| `title`, `pageDescription` | 設定中的頁面標題與描述 |
| `mySite` | 本站資訊：`title`、`url`、`logo`、`description` |
| `groups` | `Map<分組名稱, List<友站>>`，未分組放在「其他」 |
| `submissionEnabled`, `linkPageRequired` | 提交設定 |

### Finder：`friendLinkFinder`

```html
<li th:each="link : ${friendLinkFinder.listAll()}">
  <a th:href="${link.url}" th:text="${link.displayName}"></a>
  <span th:if="${link.mutual}">⇄</span>
</li>
```

| 方法 | 回傳 |
|---|---|
| `listAll()` | 所有已收錄友站 |
| `listMutual()` | 只有雙向互連的友站 |
| `groupBy()` | 依分組整理 |
| `graph()` | 宇宙網絡圖資料 |

友站欄位：`name`、`displayName`、`url`、`host`、`logo`、`description`、`group`、`priority`、`backlink`（`FOUND` / `MISSING` / `UNREACHABLE` / `UNKNOWN`）、`mutual`、`lastCheckedAt`。

### 在任何頁面嵌入網絡圖

```html
<link rel="stylesheet" href="/plugins/friend-links-universe/assets/static/universe.css" />
<div data-friend-universe style="height: 520px"></div>
<script src="/plugins/friend-links-universe/assets/static/universe.js" defer></script>
```

### 公開 API（匿名可用）

| 方法 | 路徑 | 說明 |
|---|---|---|
| GET | `/apis/api.universe.friendlink.run/v1alpha1/friendlinks` | 已收錄友站 |
| GET | `/apis/api.universe.friendlink.run/v1alpha1/graph` | 網絡圖節點、連線與統計 |
| GET | `/apis/api.universe.friendlink.run/v1alpha1/site` | 本站資訊與提交設定 |
| POST | `/apis/api.universe.friendlink.run/v1alpha1/submissions` | 提交友站 |

網絡圖連線種類：`mutual`（本站與友站互連）、`oneway`（對方尚未回連）、`unknown`、`friend-mutual` / `friend-oneway`（友站之間）、`discovered`（連到發現的星球）。

## 運作原理

```
訪客提交 ─▶ FriendLink（PENDING）─▶ 立即檢查一次 ─▶ 已回連且設定自動收錄？─▶ APPROVED
                                     │
Reconciler：新增、網址變更或超過檢查間隔時重新檢查，再排程下一次
                                     │
                  SafeHtmlFetcher（SSRF 防護）抓取友鏈頁
                                     │
          BacklinkDetector：找指向本站的 <a>，並記錄所有對外網域
                                     │
     GraphService：本站↔友站、友站↔友站、多人共同連到的「發現的星球」
```

- 網域比對會忽略大小寫與 `www.`，但**不接受子網域**（避免 `myblog.com.evil.io` 之類的誤判）。
- 友鏈頁網址必須和網站同一個網域，避免外掛被拿來抓任意網址。

## 開發

需要 JDK 21、Node 20+、pnpm 9。

```bash
./gradlew build          # 建置 JAR（含後台 UI），輸出在 build/libs/
./gradlew test           # 執行測試
./gradlew haloServer     # 用 Docker 啟動一個載入本外掛的 Halo 開發伺服器
```

後台 UI 位於 `ui/`（Vue 3 + `@halo-dev/components`），前台頁面與網絡圖是 `src/main/resources/templates/` 與 `src/main/resources/static/` 中零依賴的原生 JS。

### 發布新版

推送版本標籤後，GitHub Actions 會自動建置、測試，並把 JAR 發布到 Releases：

```bash
git tag v1.0.1 && git push origin v1.0.1
```

外掛版本號取自標籤，不用修改 `gradle.properties`。帶有後綴的標籤（例如 `v1.1.0-beta.1`）會標示為預先發布版。也可以直接在 GitHub 網頁建立 Release，JAR 會在建置完成後自動附上。

## 授權

[GPL-3.0](LICENSE)
