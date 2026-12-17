package fixture;

public class Fixture {
    public int seed;
    public Fixture(int value) { value += 3; seed = value; }
    public int add(int left, int right) { return seed + left + right; }
    public static long wide(long value, double other) { return value + (long) other; }
    public String echo(String value) { return value + seed; }
    public boolean flag(boolean value) { return !value; }
    public double fraction(double value) { return value * 2.0; }
    public void assign(int value) { seed = value; }
    private int secret(int value) { return value + 4; }
    public int privateCall(int value) { return secret(value); }
    public synchronized int locked(int value) { return value + 1; }
    public String fail() { throw new IllegalStateException("fixture-original"); }
}
