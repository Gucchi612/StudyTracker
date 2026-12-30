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
