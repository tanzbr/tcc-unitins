@echo off
rem Sobe o instrumento local: PostgreSQL/pgvector e Ollama, backend e frontend em contêineres.
setlocal
set "ROOT=%~dp0"
if not exist "%ROOT%.env" (
  echo Crie projeto\.env a partir de projeto\.env.example antes de continuar.
  exit /b 1
)
call "%ROOT%backend\mvnw.cmd" -q -f "%ROOT%backend\pom.xml" package -DskipTests
if errorlevel 1 exit /b 1
call npm.cmd --prefix "%ROOT%frontend" run build
if errorlevel 1 exit /b 1
docker compose --env-file "%ROOT%.env" -f "%ROOT%compose.infrastructure.yaml" -f "%ROOT%compose.application.yaml" up --build
exit /b %ERRORLEVEL%
