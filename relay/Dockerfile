FROM node:22-alpine
WORKDIR /app
# ffmpeg/ffprobe: tagging + square cover crop for the downloader.
# yt-dlp: YouTube fallback (pip, so it is current at build time;
# rebuild the image to update it). Soulseek itself is external (slskd).
RUN apk add --no-cache ffmpeg python3 py3-pip \
 && pip install --no-cache-dir --break-system-packages yt-dlp
COPY package.json ./
RUN npm install --omit=dev --no-audit --no-fund
COPY server.js shared-api.js download-api.js ./
USER node
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/health || exit 1
CMD ["node", "server.js"]
