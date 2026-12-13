FROM debian:trixie-slim

RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
    freerdp3-shadow-x11 openssl python3-tk xfonts-base xgalaga xvfb \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home lab
COPY scene.py start.sh /opt/rdp-lab/
USER lab
WORKDIR /home/lab
EXPOSE 3389
ENTRYPOINT ["/bin/bash", "/opt/rdp-lab/start.sh"]
CMD ["scene"]
