# テスト結果報告書

## 2026-12-30 共通基盤 ENV-00〜06

macOS arm64、Corretto 21.0.13.1、Maven 3.9.11（Wrapper 3.3.4）、Boot 4.1.3、Security 7.1.3、JUnit 6.0.3、Hibernate 7.4.15.Final、Flyway 12.4.0、JDBC 42.7.14、PostgreSQL 17.12、Docker Engine 28.3.2、Compose v2.39.1-desktop.1、Bootstrap 5.3.8。

main上で `./scripts/study test` と `./scripts/study package` が成功。同一28件を各回実行し、失敗・エラー・スキップは各0件。

| ID | 結果 |
|---|---|
| ENV-T01 | DatabaseConfigTest 22件成功。開発起動時に移行先だけtestに変更した場合は起動失敗、開発スキーマの表数0。実接続のDB名・ユーザー不一致はFoundationTestで拒否を確認。 |
| ENV-T02 | FoundationTestのDB関連4件成功。V1、実接続、テスト通常ロールのDML・DDL制限、履歴・採番保護、越境拒否を検証。別途psqlで両DBの権限と開発2ロールの越境拒否を確認。 |
| ENV-T03 | FoundationTestのMockMvc 2件成功。匿名GET・正規POSTは200、欠落・不正は403、拒否時はテスト用ハンドラの更新回数不変。 |
| ENV-T04 | docker compose up -d --wait db、restart db後も両DBのV1成功とchecksum一致、開発0件・テスト専用1件を確認。検証行だけを削除しテスト後0件。scripts/study runで127.0.0.1:8080の待受、CSSのGET 200・トークンなしPOST 403、未実装の / は404。 |

途中、別ツールの自動退避でテスト起動スクリプトとDBマウント元が一時不在となり、テスト開始とDB再起動が失敗した。mainにファイルを復元し、両方を再実行した。業務データの拒否前後比較・画面確認は各反復、資格・記録・集計の永続化と隔離復元は機能実装後かつ利用開始前に検証する。

## 2026-12-30 反復1（TASK-08-002）

Java 21、test Profile、PostgreSQL 17.12。既存の28件と追加50件を `./scripts/study package` と最終の `./scripts/study test` で各78件成功。失敗・エラー・スキップ各0件。初回は77件中1件が初期選択のHTML属性間の改行で失敗。値・selected属性・表示名を検証し空白の差だけ許容するよう修正し、101件表示も追加した。

| 対象 | 結果 |
|---|---|
| R1-T01・02・03 | CertificationIntegrationTest 42件。PostgreSQLとMockMvcで正常登録、初期値と変更、入力境界・拒否、CSRF、監査日時、既存行不変、同名、ID昇順101件、詳細・不存在、エスケープを確認。 |
| R1-T01・03 | CertificationFormTest 1件、CertificationViewTest 7件。空白と時間書式を確認。 |
| ENV-T01〜03 | DatabaseConfigTest 22件、FoundationTest 6件。誤接続防止・権限・V1・CSRFの回帰成功。 |
| 実起動 | test用接続変数のみでJava 21のJARを起動。実HTTPでトップ→0件一覧→登録画面→0分の拒否→90分の登録→詳細の成功通知と再読込時の消失→一覧反映を確認。トークンなしのHTML要求は403と再表示案内。 |
| 永続化 | テストDBで作成・更新日時の一致を確認。アプリ再起動後も一覧と詳細のID・資格名・予定日・時間・状態・結果が一致。検証行1件を片付けて0件。DBコンテナは今回は再起動していない。 |

ブラウザ連携ホストが利用できずChrome操作もタイムアウトしたため、描画・操作性の目視確認は未実施。F-001は実装済み。F-002・003の集計・達成率・試験表示等およびAC-029・034・036の集計関連は後続反復に持ち越す。
