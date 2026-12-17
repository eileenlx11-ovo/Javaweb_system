import edu.demo.service.PasswordUtil;
import java.util.Arrays;

/** 仅在管理终端生成首位管理员的口令摘要，不连接数据库。 */
public final class CloudInit {
    public static void main(String[] args) {
        var console = System.console();
        if (console == null) throw new IllegalStateException("请在本人的交互终端执行");
        char[] first = console.readPassword("管理员密码（12–64 位） ");
        char[] second = console.readPassword("再次输入 ");
        try {
            if (first == null || first.length < 12 || !Arrays.equals(first, second)
                    || !PasswordUtil.validNewPassword(new String(first)))
                throw new IllegalArgumentException("两次输入须一致，长度 12–64 位，首尾不能有空格。");
            console.printf("%s%n", PasswordUtil.hashPassword(new String(first)));
        } finally {
            if (first != null) Arrays.fill(first, (char) 0);
            if (second != null) Arrays.fill(second, (char) 0);
        }
    }
}
