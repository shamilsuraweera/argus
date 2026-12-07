import java.sql.*;
public class Pg { public static void main(String[] a) throws Exception {
  try (Connection c = DriverManager.getConnection("jdbc:oracle:thin:@//localhost:1521/FREEPDB1","argus","argus_pw"); Statement s = c.createStatement()) {
    try (ResultSet r = s.executeQuery("select privilege from session_privs where privilege like '%PROPERTY GRAPH%' order by 1")) { while (r.next()) System.out.println("priv: " + r.getString(1)); }
    try (ResultSet r = s.executeQuery("select granted_role from user_role_privs")) { while (r.next()) System.out.println("role: " + r.getString(1)); }
  } } }
