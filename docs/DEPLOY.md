# PrintMall 자동배포 (GitHub · Docker · Kubernetes)

## 구성 요약

| 단계 | 내용 |
|------|------|
| 1. GitHub Actions | `main` push → Docker 이미지 빌드 → GHCR 푸시 |
| 2. Docker | `ghcr.io/<owner>/printmall-backend` / `printmall-frontend` |
| 3. Kubernetes | `deploy/k8s/*` 적용 후 이미지 롤아웃 |

백엔드 저장소: `test01` (또는 `printmall-backend`)  
프론트 저장소: `printmall-react`

## 1) GitHub 설정

### Packages (GHCR)
- Actions가 `GITHUB_TOKEN`으로 `ghcr.io`에 push합니다.
- 패키지가 private이면 클러스터에 imagePullSecret이 필요할 수 있습니다.

### Secrets
| Secret | 설명 |
|--------|------|
| `KUBE_CONFIG` | kubeconfig 파일 전체를 **base64** 인코딩한 값. 없으면 이미지 푸시만 하고 K8s 배포는 건너뜁니다. |

```bash
# Linux/macOS
base64 -w0 < ~/.kube/config | pbcopy   # 또는 clip.exe (Windows Git Bash)

# PowerShell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.kube\config"))
```

GitHub → Settings → Secrets and variables → Actions → New repository secret  
이름: `KUBE_CONFIG`

프론트·백엔드 **양쪽 저장소**에 같은 시크릿을 넣으면 각각 배포됩니다.

## 2) 로컬 Docker

```bash
# 백엔드 + Postgres
cd test01
docker compose up -d --build
# API: http://localhost:8082

# 프론트 이미지
cd ../printmall-react
docker build -t printmall-frontend:local .
docker run --rm -p 8080:80 printmall-frontend:local
```

## 3) Kubernetes (수동)

```bash
kubectl apply -f test01/deploy/k8s/namespace.yaml
kubectl apply -f test01/deploy/k8s/postgres.yaml
kubectl apply -f test01/deploy/k8s/backend.yaml
kubectl apply -f printmall-react/deploy/k8s/frontend.yaml
kubectl apply -f test01/deploy/k8s/ingress.yaml
```

Ingress 호스트 예: `printmall.local` (hosts 파일에 Ingress IP 매핑)

```bash
kubectl -n printmall get ingress,svc,pods
```

## 4) 동작 흐름

```
git push origin main
        │
        ▼
 GitHub Actions (ci-cd.yml)
        │
        ├─ Docker build
        ├─ push ghcr.io/.../printmall-*:sha / latest
        └─ (KUBE_CONFIG 있으면) kubectl apply + set image + rollout
```

## 5) 참고

- 백엔드 컨테이너 포트: **8082**
- 프론트 nginx가 `/api`, `/auth`, `/uploads` 를 `printmall-backend:8082` 로 프록시
- DB Secret `printmall-db` 기본 비밀번호는 개발용입니다. 운영에서는 반드시 교체하세요.
