package com.liangyu.common.utils.file;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** 按实际读取量执行大小限制，避免信任 MultipartFile 声明大小。 */
public final class LimitedStreams
{
    private LimitedStreams() { }

    public static InputStream limit(InputStream input, long maximum)
    {
        if (maximum < 0) throw new IllegalArgumentException("maximum");
        return new FilterInputStream(input)
        {
            private long remaining = maximum;

            @Override public int read() throws IOException
            {
                int value = in.read();
                if (value != -1)
                {
                    if (remaining == 0) throw new IOException("文件超过允许大小");
                    remaining--;
                }
                return value;
            }

            @Override public int read(byte[] bytes, int offset, int length) throws IOException
            {
                if (length == 0) return 0;
                int count = in.read(bytes, offset, (int) Math.min(length, remaining + 1));
                if (count > remaining) throw new IOException("文件超过允许大小");
                if (count > 0) remaining -= count;
                return count;
            }

            @Override public long skip(long amount) throws IOException
            {
                if (amount <= 0) return 0;
                byte[] buffer = new byte[(int) Math.min(amount, 8192)];
                long skipped = 0;
                while (skipped < amount)
                {
                    int count = read(buffer, 0, (int) Math.min(buffer.length, amount - skipped));
                    if (count < 0) break;
                    skipped += count;
                }
                return skipped;
            }

            @Override public boolean markSupported() { return false; }
            @Override public void mark(int limit) { }
            @Override public void reset() throws IOException { throw new IOException("不支持重置受限输入流"); }
        };
    }

    public static long copy(InputStream input, OutputStream output, long maximum) throws IOException
    {
        return limit(input, maximum).transferTo(output);
    }
}
