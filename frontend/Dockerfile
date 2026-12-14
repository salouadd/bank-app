# Node 24 : version LTS maintenue (Node 20 n'est plus maintenu depuis avril 2026)
FROM node:24-alpine AS build

WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# nginx du dépôt Alpine (branche stable 1.30, correctifs de sécurité publiés plus vite que l'image
# nginxinc/nginx-unprivileged, restée en 1.30.6 vulnérable : CVE HTTP/2, HTTP/3, mail, brotli).
# nginx.conf est autonome (pid et fichiers temporaires dans /tmp, port 8080) : processus non root.
FROM alpine:3.24

RUN apk upgrade --no-cache \
    && apk add --no-cache nginx \
    && mkdir -p /usr/share/nginx/html

COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/nginx.conf

USER nginx
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/ || exit 1

# -e stderr : nginx ne tente pas d'ouvrir son journal compilé par défaut (non accessible en non root)
CMD ["nginx", "-e", "stderr", "-g", "daemon off;"]
