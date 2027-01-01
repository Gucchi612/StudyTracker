# システム構成設計書

## 1. 文書情報

StudyTracker ｜ STEP 6 基本設計 ｜ 第0.2版 ｜ 正式承認済み ｜ 作成者 開発者・AI ｜ レビュー担当 開発者 ｜ 開発者承認 2026-12-30

2026-12-19 の開発者回答によりSTEP 4・5の4文書（各0.2版）と要件第15章のC全30件を提案どおり承認。追加指摘なし。2026-12-27に追加ヒアリングと修正計画①〜⑦のA案を承認。個別決定はDEC、残課題はTBDに記す。BD-REVの対応状況は[タスク管理表](../00_project/tasks.md)第8章を参照。

## 2. 設計目的

個人の端末で資格と学習実績を管理する。ブラウザから保存先までの責務、接続境界、運用と検証の条件を定める。

## 3. 参照ドキュメント

[規約](../../AGENTS.md)・[計画](../00_project/project-plan.md)・[タスク](../00_project/tasks.md)・[要件](../01_requirements/requirements.md)・[機能](../01_requirements/feature-list.md)・STEP 6依頼第3章と承認回答。[画面](screen-design.md)が操作とF・AC、[DB](database-design.md)が永続化とMI・BR、本書が実行環境とNFの対応表を管理する。

## 4. システム構成

### ARC-001 ローカル構成

```mermaid
flowchart LR
 subgraph Mac[macOS端末]
  B[Webブラウザ]
  subgraph App[Spring Boot]
   T[組み込みTomcat] -->|HTTP受付| C[Controller]
   C -->|呼出| S[Service] -->|呼出| R[Repository]
   C -->|モデル| V[Thymeleaf] -->|HTML| T
   R -->|JPA / Hibernate / HikariCP| J[JDBC]
   F[Flyway] -->|起動時| M[移行専用JDBC]
  end
  subgraph Dock[Docker実行環境]
  D[Docker Compose] -->|作成・起動| P
  subgraph P[PostgreSQLコンテナ]
   A[(開発用DB)]
   X[(テスト用DB)]
  end
  P -->|データ領域をマウント| N[(永続化Volume)]
  end
 end
 U[利用者] -->|操作| B
 B <-->|HTTP / HTML| T
 J -->|dev PostgreSQL over TCP| A
 J -->|test PostgreSQL over TCP| X
 M -->|dev 移行 TCP| A
 M -->|test 移行 TCP| X
```

通常処理・移行とも同一Profileの経路だけを選択する。ブラウザも同一端末内。画面はサーバー側で生成する。

## 5. 技術スタック

| 区分 | 版・技術 | 根拠・確認範囲 |
|---|---|---|
| 既存端末 | macOS 26.6.2、Git 2.50.1、Docker CLI 28.3.2、Compose v2.39.1-desktop.1 | 調査時の登録JDKは24・17・16、MavenはPATH上で未検出。DB本体は未確認 |
| 比較対象 | Boot 3.5.16・JUnit 5 | [3.5系OSS提供終了](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/)のため採用しない |
| 承認済み基準 | Java 21、Spring Boot 4.1.3、JUnit 6、MockMvc、Spring Security | [4.1.3の公開](https://spring.io/blog/2026/11/20/spring-boot-4-1-3-available-now/)、[4.1系開始](https://spring.io/blog/2026/06/10/spring-boot-4/)、[OSS方針](https://spring.io/support-policy/)から計画期間内の保守を確認。[必要環境](https://docs.spring.io/spring-boot/4.1/system-requirements.html)はJava 17〜27、Maven 3.6.3以上 |
| 承認済み依存管理 | Boot 4.1.3管理下のJUnit Jupiter 6.0.3、Security 7.1.3、Flyway core・PostgreSQLモジュール12.4.0、PostgreSQL JDBC 42.7.14 | [管理版一覧](https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html)を使用。個別固定は避ける。Spring Data JPA、Hibernate、HikariCP、組み込みTomcat、Thymeleaf、Jakarta Bean Validationも管理版に従う |
| 採用方針 | HTML・CSS、Bootstrapローカル配信、削除確認ダイアログ、Docker Compose、Flyway、Git・GitHub、VSCode・Codex、Markdown・Mermaid | ローカル個人利用。確認用JavaScript等の具体化は後続工程 |
| 未確定 | Maven 3.9系、PostgreSQL 17系、Bootstrap 5系が候補 | [PostgreSQL保守表](https://www.postgresql.org/support/versioning/)・[Flyway対応表](https://documentation.red-gate.com/flyway/getting-started-with-flyway/system-requirements/supported-databases-and-versions)を参照。実装前に修正版、実環境、ブラウザを再確認 |

[MockMvcのテスト支援](https://docs.spring.io/spring-boot/4.1/reference/testing/spring-boot-applications.html)は標準テスト、Web MVCテスト、Securityテストのスターターを候補に、直接依存と推移的依存をSTEP 7で整理する。導入・起動・実機互換性は未検証。

## 6. アプリケーションアーキテクチャ

### ARC-002 3層の境界

| 層 | 責務 |
|---|---|
| プレゼンテーション | ControllerがHTTPとFormを受け、形式・必須・範囲を検証。Serviceを呼びDTOと通知をThymeleafへ渡す。Repositoryへの直接アクセス禁止 |
| ビジネスロジック | Serviceが資格・記録の存在、所属、削除可否、JST日付を検証。要求ごとにJST基準日、週・月の範囲と対象資格を決め、取得した合計から達成率を計算・四捨五入し、試験までの日数と結果表示を決める。更新は1操作1トランザクションで失敗時は全体を取り消す |
| データアクセス | RepositoryがEntityの検索・登録・更新・削除とService指定条件による合計の取得を担う。期間判定・達成率計算は行わない。制約違反は上位層に伝える |

## 7. 通信設計

### ARC-003 接続境界

| 区間 | 通信・候補 | 制限 |
|---|---|---|
| 同一端末ブラウザ→Tomcat | HTTP 127.0.0.1:8080 | サーバーをIPv4ループバックのみにバインド |
| アプリ・Flyway→DB | JDBC経由 PostgreSQL over TCP 127.0.0.1:5432 | ホストの127.0.0.1限定でコンテナ内5432へ転送。コンテナ内は専用ネットワークから到達可能にする |

調査時のlsofで両ポートの待受表示なし。起動時に再確認し、競合時はホスト側番号と接続設定を合わせて変更。全IF公開や外部転送は禁止。

## 8. 開発環境・テスト環境設計

### ARC-004 接続分離

```mermaid
flowchart TB
 M[同じGit管理の移行履歴] --> D[dev専用Flyway]
 M --> T[test専用Flyway]
 subgraph PG[同一PostgreSQLコンテナ]
  A[(studytracker)]
  B[(studytracker_test)]
 end
 D -->|開発移行ロール| A
 T -->|テスト移行ロール| B
 X[devアプリ] -->|開発用ロール| A
 Y[test実行・初期化] -->|テスト用ロール| B
```

1. Spring Boot Profilesはdevまたはtestの片方を明示。共通設定に既定の接続先を置かない。テスト起動側でtestを必須とし開発用秘密を渡さない。
2. DataSource作成・Flyway実行より前に実効設定のプロファイル、ホスト、ポート、DB名、ロールを環境別許可リストと照合。別URL、複数接続先、未設定、不一致なら接続前に停止。移行用にも適用する。
3. 両DBでPUBLICのCONNECTを外し、各環境のロールに自環境だけ許可。相互継承・管理者権限なし。用途別4ロールのうち移行ロールのみ対象スキーマのDDL可。通常実行は業務DMLと必要な採番権限に限定。
4. 初期化前に実接続のDB・ユーザーを再照合し、不一致なら中断。テスト専用データのみ初期化。誤設定で接続が拒否されることを後続工程で検証する。

#### 環境別の許可リスト（DEC-015）

| Profile | DB | 通常実行 | Flyway |
|---|---|---|---|
| dev | studytracker | studytracker_app | studytracker_migration |
| test | studytracker_test | studytracker_test_app | studytracker_test_migration |

#### 接続可否マトリクス

全経路で接続前に設定を検証し、接続直後に実DB名・実効ロールを照合する。移行やデータ変更を許可するのは必要な照合がすべて成功した後。次表の拒否条件は許可条件より優先する。

| 実行条件 | 通常接続 | Flyway | テストデータ初期化 |
|---|---|---|---|
| dev → 開発DB | 許可 | 専用ロールで許可 | 禁止 |
| dev → テストDB | 拒否 | 拒否 | 禁止 |
| test → テストDB | 許可 | 専用ロールで許可 | test限定で再照合後に許可 |
| test → 開発DB | 拒否 | 拒否 | 拒否 |
| Profile未指定 | 起動中断 | 実行不可 | 実行不可 |
| dev・test同時 | 起動中断 | 実行不可 | 実行不可 |
| 移行先だけ別環境 | 起動中断 | 移行前に拒否 | 実行不可 |
| 初期化先が開発DB | テスト中断 | 初期化に流用禁止 | 書込前に拒否 |
| 通常・移行いずれかの必須設定不足 | 接続前に中断 | 代替接続禁止 | 実行不可 |
| DB名・ロール不一致 | 業務開始前に拒否 | 移行前に拒否 | 初期化前に拒否 |

権限の詳細はDB第5章。初期化はテスト通常ロールの許可範囲で行い、管理者・移行ロールを使わない。

## 9. 設定管理

### ARC-005 設定責任

| 候補 | 管理者・役割 |
|---|---|
| compose.yml | 開発者がDBイメージ、公開先、Volume、初期設定変数の参照を管理 |
| application.yml | 共通表示・移行・検証方針のみ |
| application-dev.yml / application-test.yml | 開発者が環境別に異なる接続変数名を参照。代替接続先なし |
| .env | 端末所有者がCompose補間用の実値を管理。Git除外・権限制限 |
| .env.example | 開発者が変数名と用途だけをGit管理。秘密は空欄 |

Composeが読む.envはホスト上のJavaへ自動継承させない。起動者が対象環境のURL・ユーザー・パスワードをシェルまたはIDEのプロセス環境に限定して渡す。DB初期管理用の秘密はアプリへ渡さない。

各Profileで通常用と移行用の2組を独立管理する。両方にURL・ユーザー名・パスワードの明示設定が必須。同じDBでもURLを個別に照合する。[Flywayの未設定項目には通常接続値が使われ得る](https://docs.spring.io/spring-boot/4.1/how-to/data-initialization.html)ため、代替値の解決前に元の設定の欠落・空値を検出して停止し、解決後も用途と環境を再確認する。診断には設定項目と拒否理由だけを示す。

## 10. DBスキーマ管理

### ARC-006 移行順序

両DBの作成と権限準備後、同一の `src/main/resources/db/migration/` からFlywayで未適用分を順に適用する。命名は `V<一意な昇順番号>__<英小文字と下線の説明>.sql`。Git管理し適用済みは原則不変。修正も新しい版で行う。移行失敗・履歴不一致時は起動を止める。移行後Hibernateのvalidateでマッピングを照合し、自動生成・更新や別の初期化経路は使わない。制約・索引の一致は別途DB結合時に確認。

## 11. 非機能要件への対応

### ARC-007 性能と容量

資格100件・記録10,000件の同時保持を前提に、資格別集計は一括取得し資格ごとの反復照会を避ける。記録はページ単位で取得し集計は全対象から計算。2秒以内は合格条件であり未測定。全10件の対応と検証先は第15章に集約する。

## 12. セキュリティ設計

ARC-003〜005を併用し、Spring Securityで全画面に認証なしでアクセス可能とする。ログイン・独自認証は設けない。CSRF保護を有効にし、登録・更新・削除の全POSTでトークン欠落・不正なら業務処理前に拒否する。GETは参照専用。削除承諾の検証は別途必須。出力をエスケープし、学習記録編集では資格IDの指定を検出してから編集可能項目だけを取り込む。秘密・接続文字列・例外詳細を画面やログに出さない。実値ファイルはGit除外を確認してから作成する。

## 13. 運用設計

### ARC-008 ローカル運用

| 場面 | 主体・責任 |
|---|---|
| 初回構築 | 開発者がComposeでPostgreSQLとVolumeを準備。4ロールとは別の管理者で2DB、ロール、権限とスキーマ管理境界を用意。既存領域は確認し、再初期化しない |
| 通常起動 | Spring Bootが接続条件を確認し、Flyway移行、Hibernate検証後に通常ロールで業務処理 |
| 再起動・再作成 | Composeで同じVolumeを再利用。初回処理を繰り返さず既存DB・データを保持 |
| マイグレーション | Flywayが業務スキーマと履歴を管理。未適用分のみ反映し新規オブジェクトの権限も確認 |
| テスト初期化 | test専用の実行経路で第8章を再確認しテストデータだけを対象とする |
| 手動退避・復元 | 開発者が開発DBのみを手動退避。DB第17章に従い手順をSTEP 8でREADMEに記載し、利用開始前に隔離環境で検証 |

前提ツール・変数・ポートを確認し、ComposeでDB起動 → 接続可能状態を確認 → devでアプリ起動 → 移行・検証成功後に / を開く。停止はアプリ終了後にDB停止。再作成時も同じVolumeを再利用。再起動前後に資格・記録・累計を照合。READMEへの手順反映は実装工程に引き継ぐ。

## 14. 設計上の制約

ローカル単独利用に限定。バージョンの互換性確認は実機動作の保証を含まない。

| 設計判断ID | 設計項目 | 選択肢 | 採用候補 | 採用理由 | デメリット | 承認状況 |
|---|---|---|---|---|---|---|
| DEC-001 | DB構築 | 直接導入／Compose | Compose | 再現性 | Dockerが必要 | 確定 |
| DEC-002 | アプリ実行 | ホスト／コンテナ | macOS直接 | デバッグ容易 | JDK差異 | 確定 |
| DEC-003 | 別DBの配置 | 同一／別コンテナ | 同一に2DB | 軽量 | 停止・Volume障害を共有 | 確定 |
| DEC-004 | 移行 | 手動／Flyway | Flyway | 適用履歴 | 版管理が必要 | 確定 |
| DEC-005 | Hibernate | validate／更新 | validate | DDL経路を一本化 | 不一致時起動不可 | 確定 |
| DEC-014 | 技術版 | Boot 3／4 | 4.1.3・JUnit 6 | 保守と互換性 | 環境更新 | 確定 |
| DEC-015 | DBロール | 環境別／用途も分離 | 4ロール | 誤接続・過剰権限を防止 | 初期準備 | 確定 |
| DEC-019 | CSRF | 独自／標準 | Spring Security | 標準検証 | フォーム・テスト対応 | 確定 |

## 15. 要件トレーサビリティ

| 要件ID | 要件概要 | 関連設計書 | 設計項目ID | 対応方針 | 対応状況 |
|---|---|---|---|---|---|
| NF-001・AC-019 | 性能 | 構成 | ARC-007 | 通常操作2秒以内を測定 | 設計案・未検証 |
| NF-002・AC-020 | 容量 | 構成 | ARC-007 | 両件数で一覧・集計の欠落確認 | 設計案・未検証 |
| NF-003・AC-021 | 運用性 | 構成 | ARC-008 | 端末で起動・停止 | 設計案・未検証 |
| NF-004・AC-022 | 永続性 | 構成 | ARC-008 | Volume再利用と再起動比較 | 設計案・未検証 |
| NF-005・AC-023 | セキュリティ | 構成 | ARC-005 | 秘密の混入確認 | 設計案・未検証 |
| NF-006・AC-024 | セキュリティ | 構成 | ARC-003 | 別端末から接続不可を確認 | 設計案・未検証 |
| NF-007・AC-025 | ユーザビリティ | 画面 | SCR-002 | 全画面で日本語表示 | 設計案・未検証 |
| NF-008・AC-026 | ユーザビリティ | 画面 | SCR-007 | 項目別理由を表示 | 設計案・未検証 |
| NF-009・AC-027 | 保守性 | 構成 | ARC-002 | 各書のIDを実装・テストに継承 | 設計案・未検証 |
| NF-010・AC-028 | 運用性 | 構成 | ARC-008 | READMEに沿って初期画面まで再現 | 手順作成待ち |

NF-005・006の補足統制として、ARC-004で3経路の誤接続時に移行・初期化・業務更新が始まらないこと、DEC-019で全POSTのCSRF拒否時に業務データ・監査日時・集計が不変であることを確認する。NF-004の通常再起動とDEC-020の手動復元は別に検証する。

## 16. 未確定事項・後続工程への引継ぎ

| TBD-ID | 確認事項 | 現在の状態 | 今回の決定内容 | 決定根拠 | 残存する確認事項 | 決定予定工程 | 関連設計ID | 関連レビュー指摘ID |
|---|---|---|---|---|---|---|---|---|
| TBD-005-03 | 2秒の測定条件 | 後続工程へ持越し | 操作別に測定 | NF-001 | 環境・件数・起終点・回数・判定 | STEP 7 | ARC-007 | BD-REV-020 |
| TBD-012 | 技術版 | 解消済み | Boot 4.1.3・JUnit 6 | A案① | 環境は次行 | STEP 6 | DEC-014 | BD-REV-001 |
| TBD-013 | 環境 | 後続工程へ持越し | 管理版優先 | A案① | 端末・ポート・修正版 | STEP 8 | ARC-003 | BD-REV-008 |
| TBD-014 | 誤接続・初期化（TBD-018候補含む） | 方針決定・実現方式未決定 | 4ロール・事前照合 | A案② | 起動制御、設定検証と初期化方法 | STEP 7 | ARC-004・005 | BD-REV-002〜004 |

TBD-019候補はARC-008、TBD-020候補はDEC-019で方針決定。STEP 7でパッケージ・3層のクラス、Form・DTO・Entity、例外処理、Security設定、MockMvcでの正常・異常・境界検証を具体化する。

TBD-001-01〜15・002-01〜03は画面第10章とDB第9・12章、003-01〜08は画面第10章とDB第11・14章、005-01〜02はARC-007に反映。010-01〜02は要件第3・7・8章の課題と利用の流れを設計の前提とした。

要件定義へ差し戻す未決のC項目はなし。Dの残りは画面第14章。設計候補の承認と前工程の承認を区別する。

## 17. 改訂履歴

| 日付 | 版 | 変更内容 |
|---|---|---|
| 2026-12-19 | 0.1 | 基本設計レビュー用初稿を作成 |
| 2026-12-27 | 0.2 | 技術版・接続権限・CSRF・運用と責務分担を改訂 |
| 2026-12-30 | 0.2 | 開発者が正式承認（設計変更なし） |

## CR-002

同一オリジン・プロファイル内でlocalStorageとWeb Locksを共有しstorageイベントで同期。時計・Web Audioは端末側、計測中の定期通信なし。保存値は未検証入力として扱い、POSTはCSRF必須。DB接続・表・移行は変更しない。

## CR-003 共通UIと画像配信
Bootstrap 5.3.8のCSS・JSをローカル配信。共通FragmentでOffcanvasと画像を表示。資格POSTはmultipart（ファイル2MiB、リクエスト3MiB）、従来のCSRFを適用。Java 21 ImageIOで変換し、JPAと同じDataSourceのJdbcClientでBYTEAを保存。画像GETは /certifications/{id}/icon。PNGまたは未設定時は標準画像への302、いずれもno-cache。資格なしは404。

## CR-004
画像の入力検査・再描画を共用し、教材のみ長辺640px、PNG最大1MiB、超過時は追加縮小。外部画像はブラウザだけが直接HTTPS取得する。Referer抑制、CSP、標準画像への代替を適用。送信元IPの伝達、DNS・転送先、リンク切れ、オフライン時の取得不能は残る。
DEC-CR004-25改訂によりタイマーは同一オリジンの別キー studytracker.timer.v2 を使用し、旧キー studytracker.timer と同じWeb Lockで直列化する。
