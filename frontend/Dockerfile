# ==========================================
# ETAPA 1: Compilación Angular (Build Stage)
# ==========================================
FROM node:20-alpine AS build
WORKDIR /app

# Copiar archivos de dependencias
COPY package*.json ./
RUN npm ci --legacy-peer-deps

# Copiar código fuente y compilar para producción
COPY . .
RUN npm run build --configuration=production

# ==========================================
# ETAPA 2: Servidor Web Nginx (Runtime Stage)
# ==========================================
FROM nginx:alpine
WORKDIR /usr/share/nginx/html

# Eliminar archivos por defecto de nginx
RUN rm -rf ./*

# Copiar artefactos compilados (detecta automáticamente dist/frontend/browser o dist/frontend)
COPY --from=build /app/dist/frontend/ /tmp/dist/
RUN if [ -d "/tmp/dist/browser" ]; then \
        cp -r /tmp/dist/browser/* /usr/share/nginx/html/; \
    else \
        cp -r /tmp/dist/* /usr/share/nginx/html/; \
    fi && rm -rf /tmp/dist

# Copiar configuración personalizada de Nginx
COPY nginx.conf /etc/nginx/conf.d/default.conf

# Exponer el puerto 80
EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]
