# 処理設計書

## ENV-00 ARC-004〜006
dev/test単独指定と通常・移行の全設定を許可リストで検証してから接続する。両接続の実DB・ユーザー照合後に専用スキーマでFlywayを実行し、通常接続をHikariCPとHibernateのvalidateに渡す。失敗時は起動中止。テストデータはtest通常接続を再照合したトランザクション内だけで用意しロールバックする。

BootのFlyway自動構成を除外し、DatabaseConfigで明示実行する。接続URLはARC-003の固定値とDB名を完全一致で比較する。テストクラスパスのtest-only.markerがある場合はtest以外を拒否する。初期化時は同一接続でCheckedDataSource.verifyを実行する。通常起動でデータを投入・消去しない。

## 反復1（SCR-002〜004）
- GET / は /certifications へ転送。GET /certifications はID昇順全件、GET /certifications/{id} は単件を読み取り専用で取得。不正・不存在は一覧へリダイレクトし通知する。
- GET /certifications/new だけで初期値を設定。取消は一覧へGET。POST /certifications はCSRF検証後にMI-001〜005・DEC-018を適用し、違反時は概要・項目別理由と入力を再表示する。
- 正常時は1トランザクションで新規保存し両監査日時を同じ時点に設定。生成IDの詳細へPRGし成功を一度通知。永続化失敗時はロールバックし内部情報を表示しない。

## 反復2（SCR-005）
一覧・詳細から GET /certifications/{id}/edit で保存値を表示する。目標は整数分、予定日なしは空欄。取消は対象詳細へGET。POSTは同じURLでCSRFと登録共通の入力条件を検証し、違反時は入力と項目別理由を再表示。不正ID・対象消失は一覧へ理由を通知する。
正常時は更新トランザクションで対象行をロックして取得し、正規化・型変換後の値を設定する。JPAの変更検知で差がある時だけUPDATEと監査更新を行い、作成日時は維持。完了後は詳細へPRGする。
