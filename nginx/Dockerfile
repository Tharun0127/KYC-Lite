# =============================================================================
# Edge image: builds the React bundle, then serves it from NGINX.
#
# Two stages so the runtime image carries no Node, no node_modules and no
# source: it holds the compiled assets and the configuration, and nothing else.
# =============================================================================

# --- Stage 1: build the bundle ----------------------------------------------
FROM node:22.11-alpine AS build

WORKDIR /build

# Copy the manifests first. This layer is cached until a dependency actually
# changes, so an ordinary source edit does not reinstall the tree.
COPY frontend/package.json frontend/package-lock.json* ./
RUN npm ci --no-audit --no-fund

COPY frontend/ ./
RUN npm run build

# --- Stage 2: serve ---------------------------------------------------------
FROM nginx:1.27-alpine AS runtime

# The stock image ships a default site that would shadow ours.
RUN rm -f /etc/nginx/conf.d/default.conf

COPY nginx/nginx.conf     /etc/nginx/nginx.conf
COPY nginx/api_proxy.conf /etc/nginx/api_proxy.conf
COPY nginx/50x.html       /usr/share/nginx/html/50x.html
COPY --from=build /build/dist /usr/share/nginx/html

# The nginx image already defines an unprivileged `nginx` user and runs its
# workers as that user; the master needs root only to bind port 80.
RUN chown -R nginx:nginx /usr/share/nginx/html \
    && chmod -R a-w /usr/share/nginx/html

EXPOSE 80

HEALTHCHECK --interval=15s --timeout=3s --start-period=5s --retries=3 \
    CMD wget --quiet --tries=1 --spider http://localhost/healthz || exit 1

CMD ["nginx", "-g", "daemon off;"]
