package jp.nicoreader;
interface KickPhoneTunnelHandle extends AutoCloseable {
 void start();boolean connected();boolean childAlive();@Override void close();
}
