# 資格学習管理アプリ「StudyTracker」

## 起動（macOS）

リポジトリ直下で実行する。Docker Desktopを起動し、JDK 21を用意する。この端末では `.local/jdk/Contents/Home` をスクリプトが優先する。他の端末では `export JAVA_HOME="$(/usr/libexec/java_home -v 21)"` でシェル内だけ設定する。初回はMavenとイメージの取得にネット接続が必要。

```sh
# 新規環境で .env と既存Volumeがない場合のみ実行
./scripts/init-env
```

既存環境では上の手順を省略する。.env（権限600）は自動生成した秘密を含む。再生成しても既存DBのパスワードは変わらない。紛失時は再初期化せず管理者に確認する。内容や展開済みのCompose設定を共有しない。

```sh
docker compose up -d --wait db
docker compose ps
./scripts/study test
./scripts/study package
./scripts/study run
```

testは `./mvnw test`、packageは `./mvnw package`（テスト含む）、runは `./mvnw spring-boot:run`。スクリプトが.envの対象環境の6項目だけを選択する。開発はdev、テストはtest。外部のSPRING_DATASOURCE_*、SPRING_FLYWAY_*等で上書きしない。ポート5432・8080が競合したら他プロジェクトを停止せず、接続許可リストを含め変更範囲を確認する。

## 資格登録・一覧・詳細・編集（反復1〜2）

1. [トップ](http://127.0.0.1:8080/)の共通ナビゲーションから資格一覧（`GET /certifications`）へ進む。ID昇順で全件表示する。
2. 「資格を登録」（`GET /certifications/new`）で資格名・目標学習時間を入力する。予定日は任意。状態は未着手、結果は未受験から変更できる。
3. 「登録する」（`POST /certifications`）で詳細（`GET /certifications/{id}`）へ移動する。90分なら「1時間30分」と表示される。「資格一覧へ戻る」で同じIDを確認する。
4. 一覧の「編集」または詳細の「資格を編集」から `GET /certifications/{id}/edit` を開く。IDを確認して5項目を編集し、「更新する」で同じURLにPOSTする。更新後は詳細に戻る。「キャンセル」は変更を保存せず詳細へ戻る。

通常起動では開発DBに保存される。削除の確認には下記のテスト用起動手順を使う。一覧の資格名から詳細を開くと、進捗と試験情報を確認できる。

## 学習記録の登録・一覧（反復3）

1. [学習記録一覧](http://127.0.0.1:8080/study-records)（SCR-006）を開く。資格がない場合は先に資格を登録する。
2. 「学習記録を登録」（SCR-007、`GET /study-records/new`）で資格と学習方法を選び、学習日と時間を入力する。資格詳細から開くとその資格が初期選択される。登録前は別資格に変更できる。
3. 学習日は日本時間の今日以前、時間は1件につき1〜1,440分。メモは任意で改行を含め1,000文字以内。登録（`POST /study-records`）後は選択した資格の一覧へ移る。キャンセルは呼出元に戻る。
4. 「絞り込む」で資格別に確認し、「全件に戻す」で解除する。学習日降順、同日は記録ID降順で50件ずつ表示する。`certificationId` は資格ID、`page` は1始まりのページ番号。

同一内容の記録も別件として保存される。開発DBでは残してよいデータで確認する。資格詳細を開き直すと最新の集計が表示される。

## 学習記録の編集・削除（反復4）

1. [学習記録一覧](http://127.0.0.1:8080/study-records)で資格と記録IDを確認する。「編集」から学習日、時間、メモ、学習方法を変更できる。所属資格は変更できない。
2. 「更新する」で一覧に戻る。「キャンセル」は保存しない。いずれも資格の絞り込みとページ番号を維持し、日付変更で並びが変わっても移動先を追跡しない。
3. 「削除」で資格・学習日・時間・記録IDを確認する。取消時は送信されない。承諾すると対象の1件だけが削除され、元のページがなくなれば最後の有効なページへ戻る。削除の動作確認には、消してよい検証用の記録を使う。
4. JavaScriptや確認ダイアログを利用できない場合は削除できない。確認を求める通知が出た場合は一覧を開き直し、最新の内容を確認する。

## 資格削除（反復5）

この端末では通常起動中のアプリを止め、リポジトリ直下で次を実行する。テスト用DBで手動確認中は自動テストを並行実行しない。

```sh
docker compose up -d --no-recreate --wait db
./scripts/study package && python3 - <<'PYTHON'
import os, pathlib
env = {k: os.environ[k] for k in ('HOME','PATH','LANG','TMPDIR') if k in os.environ}
env.update(line.split('=', 1) for line in pathlib.Path('.env').read_text().splitlines() if line.startswith('TEST_'))
env['SPRING_PROFILES_ACTIVE'] = 'test'
java = '.local/jdk/Contents/Home/bin/java'
os.execve(java, [java, '-jar', 'target/studytracker-0.0.1-SNAPSHOT.jar'], env)
PYTHON
```

1. 起動ログのプロファイルが `test` であることを確認し、[資格一覧](http://127.0.0.1:8080/certifications)から検証用資格を新規登録する。以降はそのIDだけを操作する。
2. 詳細の「資格を削除」で資格名・ID・試験予定日を確認する。取り消して再読込し、資格が残ることを確認する。
3. その資格に記録を1件登録し、詳細で資格削除を承諾する。「学習記録があるため削除できません」と表示され、資格と記録が残ることを確認する。
4. 学習記録一覧でその記録だけを削除し、再び詳細で資格削除を承諾する。一覧で成功通知と対象IDの消失を確認する。Ctrl+Cでアプリを止める。

## 資格別の進捗と試験情報（反復6）

上の反復5の手順でテスト用JARを起動し、検証用資格だけで確認する。

1. 目標120分、試験予定日を明日、未受験で登録する。詳細で累計・今週・今月が各0分、達成率0%、残り1日を確認する。
2. 今日の記録を60分登録し、資格一覧から同じIDを開く。各1時間、50%になる。目標を90分に編集すると67%になる。
3. 試験結果を合格にすると残り日数に代わって合格を表示する。未受験に戻すと日付で再判定する。
4. 記録を今週にも今月にも含まれない過去の日付に移し、108分に編集する。累計1時間48分、今週・今月は0分、120%になる。記録を削除すると各0分、0%に戻る。検証用資格を削除して停止する。

集計は日本時間の学習日を基準に月曜〜日曜、暦月、全期間を対象とする。全資格の集計はダッシュボードに表示する。

## ダッシュボード（反復7）

[トップ](http://127.0.0.1:8080/)は [ダッシュボード](http://127.0.0.1:8080/dashboard) に移動する。共通ナビゲーションから資格一覧・学習記録一覧・ダッシュボードを開ける。全資格の学習時間と資格ID順の進捗を表示する。各行から資格詳細に移動できる。

動作確認には上記「資格削除（反復5）」のテスト用JARを使う。

1. 資格0件なら全体各0分と資格登録案内を確認。「資格一覧へ」から目標120分の同名資格を2件登録し、IDと記録なし・0%を確認する。
2. 今日の記録をそれぞれ60分・150分登録する。全体各3時間30分、各資格50%・125%を確認。行を開き、ID・達成率・試験状況を詳細と照合する。
3. 記録の学習日や時間、資格の目標や試験結果を変更して再表示する。検証用の記録と資格のみを順に削除し、合計と表示行を確認する。

## 疎通確認・停止

別ターミナルで次を実行すると、CSSのGET相当のHEADは200、トークンなしPOSTは403。停止は起動側でCtrl+C、その後 `docker compose stop db`。通常停止ではVolumeを削除しない。

```sh
curl -I http://127.0.0.1:8080/vendor/bootstrap/bootstrap.min.css
curl -i -X POST http://127.0.0.1:8080/vendor/bootstrap/bootstrap.min.css
```

## DB管理

PostgreSQL 17のNamed Volumeを利用する。初回のみdocker/init.sqlで管理者と別に環境・用途別の4ロールを準備する。アプリ起動時に両接続を照合しFlywayでstudyスキーマを移行後、Hibernateで検証する。適用済みSQLを編集せず、新規移行で業務表ごとに通常ロールへDMLを明示付与する。

```sh
for db in studytracker studytracker_test; do
  docker compose exec -T db psql -U studytracker_admin -d "$db" \
    -c 'SELECT current_database(), version, checksum, success FROM study.flyway_schema_history'
done
```

開発DBの手動退避はアプリ停止後、リポジトリ外の本人専用ディレクトリに保存する。

```sh
umask 077
backup_dir=$(mktemp -d "$HOME/studytracker-backup.XXXXXXXX") &&
docker compose exec -T db pg_dump -U studytracker_admin -d studytracker -Fc > "$backup_dir/dev.dump" &&
docker compose exec -T db pg_restore -l < "$backup_dir/dev.dump"
```

復元は退避元と復元先を照合し、同じロールがある隔離したPostgreSQLの空DBで `pg_restore --exit-on-error -d <隔離DB名> <退避ファイル>` を実行する。利用開始前にスキーマ、件数、親子関係、集計を照合する。既存DBへの上書きは別途承認と事前退避が必要。
