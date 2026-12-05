# Infraestrutura local

O Compose inclui PostgreSQL/pgvector e Ollama. O backend e o frontend são adicionados por `compose.application.yaml`. Todas as portas publicadas estão vinculadas a `127.0.0.1`.

O procedimento de inicialização e o download dos modelos estão no [README principal](../../README.md). A configuração usa `projeto/.env`, que deve ser criado a partir de `.env.example` e permanecer fora do Git.

O Wazuh é externo a esta infraestrutura e só é necessário para o polling ao vivo. Para ativá-lo, configure `TCC_WAZUH_POLLING_ENABLED=true`, o endereço HTTPS do Indexer e credenciais próprias com permissão de leitura em `WAZUH_INDEXER_*`. Mantenha a verificação TLS habilitada e providencie um certificado confiável. Nenhuma mutação é enviada ao Wazuh pelo aplicativo.

Scripts de ataque, preparação das VMs, chaves SSH e configurações operacionais do laboratório original não são distribuídos nesta versão pública.
