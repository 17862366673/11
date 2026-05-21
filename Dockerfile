FROM docker.m.daocloud.io/library/node:20-bookworm

RUN apt-get update && apt-get install -y --no-install-recommends \
    git \
    gcc \
    binutils \
    procps \
    patch \
    curl \
    wget \
    ca-certificates \
    openssh-server \
    bash \
    && rm -rf /var/lib/apt/lists/*

COPY ssh_plugin/ /opt/ssh_plugin/

RUN sed -i 's/\r$//' /opt/ssh_plugin/*.sh \
    && chmod +x /opt/ssh_plugin/*.sh \
    && SSH_PASSWORD=password SSH_PORT=22 /opt/ssh_plugin/install_ssh.sh

WORKDIR /app

COPY repo/ /app/

RUN corepack enable \
    && corepack prepare pnpm@9 --activate \
    && pnpm config set registry https://registry.npmmirror.com

RUN pnpm install --frozen-lockfile

RUN pnpm exec vite --version \
    && pnpm exec vue-tsc --version

RUN rm -rf .git \
    && git config --global user.email "annotator@example.com" \
    && git config --global user.name "annotator" \
    && git init \
    && git add . \
    && git commit -m "initial commit"

RUN mkdir -p /installed-agent

EXPOSE 22

ENTRYPOINT ["/opt/ssh_plugin/entrypoint.sh"]

CMD ["bash"]