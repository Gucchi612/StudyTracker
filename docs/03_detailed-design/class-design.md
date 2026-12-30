# クラス設計書

## ENV-00 共通基盤
com.studytracker に起動クラス、config にDB接続検証・Flyway実行とSecurity設定を置く。業務用の controller、service、repository、entity、form、dto は反復ごとに追加。全URLを認証不要とし、標準CSRF保護を維持する。

DatabaseConfigが環境別許可リストと接続順序を管理し、CheckedDataSourceが物理接続を照合する。SecurityConfigでフィルタを定義。entity.CertificationはTBL-001のHibernate検証用に列だけをマッピングし、業務機能と監査処理は反復1に持ち越す。
