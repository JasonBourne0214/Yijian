package local.board;
final class Line {
 static final String START="rnbakabnr........."+".c.....c."+"p.p.p.p.p"+".................."+"P.P.P.P.P"+".C.....C."+".........RNBAKABNR";
 static final String PUZZLE="...aka..."+".....P..."+"....b...."+"r...N...."+"........."+"........R"+"........."+"..n......"+"........."+"....KA...";
 static final String[] MOVES={"h2e2","h9g7","h0g2","i9h9","i0h0","c6c5","c3c4","b9c7","b0c2","c5c4","h0h6","b7a7","a0b0","a9b9","c0a2","c4c3","h6g6","h7i7","g3g4","c3b3"};
 static int index(String m,int i){return (m.charAt(i)-'a')+('9'-m.charAt(i+1))*9;}
 static char[] board(String start,String[] moves,int step){
  char[] b=start.toCharArray();
  for(int i=0;i<step;i++){
   String m=moves[i];int f=index(m,0),t=index(m,2);
   b[t]=b[f]; b[f]='.';
  }
  return b;
 }
}
